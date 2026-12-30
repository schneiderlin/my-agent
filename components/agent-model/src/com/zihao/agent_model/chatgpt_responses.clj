(ns com.zihao.agent-model.chatgpt-responses
  "Stateless ChatGPT plan inference. No relay credentials, retries or background requests."
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [com.zihao.agent-async.interface :as async]
            [missionary.core :as m])
  (:import [java.io BufferedReader InputStream InputStreamReader IOException]
           [java.net URI]
           [java.net.http HttpClient HttpClient$Redirect HttpRequest HttpRequest$BodyPublishers
            HttpResponse$BodyHandlers HttpTimeoutException]
           [java.nio.charset StandardCharsets]
           [java.time Duration]
           [missionary Cancelled]))

(set! *warn-on-reflection* true)

(def ^:private client
  (delay (-> (HttpClient/newBuilder)
             (.followRedirects HttpClient$Redirect/NEVER)
             (.connectTimeout (Duration/ofSeconds 20))
             .build)))

(defn- send! [^HttpRequest request]
  (let [response (.send ^HttpClient @client request (HttpResponse$BodyHandlers/ofInputStream))]
    [(.statusCode response) (.body response)]))

(defn- failure [category status code]
  ;; Keep :model_call_failed for the graph host and session loop. The public
  ;; facts survive both streaming and persistence without exposing provider text.
  (let [facts (cond-> {:category category :stage :Invoke :provider "openai"
                       :chatgpt-code (or code (case category
                                                :Authentication "authentication_failed"
                                                :RateLimit "rate_limit_exceeded"
                                                "request_failed"))
                       :retryable? (or (boolean (#{:Timeout :Transport :Provider} category))
                                       (= code "refresh_rate_limited"))}
                status (assoc :status-code status))]
    (ex-info "ChatGPT plan request failed"
             (cond-> {:code :model_call_failed :error facts
                      :model/error (if (= :ContextOverflow category) :context-overflow category)}
               code (assoc :error/trusted (assoc facts :diagnostic code))))))

;; Only recognized codes may cross the transport boundary, never raw messages,
;; error bodies, headers, exception causes or tool argument parse failures.
(def ^:private categories
  {"context_length_exceeded" :ContextOverflow
   "token_expired" :Authentication
   "access_token_expired" :Authentication
   "invalid_token" :Authentication
   "usage_limit_reached" :RateLimit
   "rate_limit_exceeded" :RateLimit
   "subscription_sharing_usage_limit_exceeded" :RateLimit
   "subscription_sharing_usage_unavailable" :Provider
   "subscription_sharing_user_unavailable" :Provider
   "subscription_sharing_user_not_eligible" :Authentication
   "subscription_sharing_invalid_user" :Authentication
   "subscription_sharing_route_not_supported" :InvalidRequest
   "subscription_sharing_unsupported_capability" :InvalidRequest
   "chatpass_v2_scope_not_authorized" :Authentication
   "chatpass_v2_invalid_authorization_context" :Authentication})

(defn- provider-failure [status error]
  (let [code (some #(when (categories %) %) [(get error "code") (get error "type")])]
    (failure (or (categories code)
                 (get {401 :Authentication 403 :Authentication 429 :RateLimit 400 :InvalidRequest}
                      status :Provider))
             status code)))

(defn- invalid! [] (throw (failure :InvalidResponse nil nil)))

(defn- assistant-input [block]
  (cond
    (get block "id") {:type "function_call" :namespace "agent" :call_id (get block "id")
                      :name (get block "name") :arguments (json/write-str (get block "args"))}
    (get block "text") {:role "assistant" :content (get block "text")}))

(defn- input-content [content]
  (if (every? #(string? (:text %)) content)
    (apply str (map :text content))
    (mapv (fn [{:keys [text media_type data_base64]}]
            (cond
              (string? text) {:type "input_text" :text text}
              (and (#{"image/png" "image/jpeg" "image/webp" "image/gif"} media_type)
                   (seq data_base64))
              {:type "input_image" :image_url (str "data:" media_type ";base64," data_base64)}
              :else (throw (ex-info "Image asset unavailable or unsupported" {:code :image_unavailable}))))
          content)))

(defn- input-items [{:keys [role content id]}]
  (case role
    :assistant (keep assistant-input content)
    :user [{:role "user" :content (input-content content)}]
    :tool [{:type "function_call_output" :call_id id :output (input-content content)}]))

(defn- body [{:keys [remote-model effort]} prompt tools messages]
  (when (str/blank? remote-model)
    (throw (failure :Configuration nil nil)))
  (cond-> {:model remote-model :store false :stream true :instructions prompt
           :input (into [] (mapcat input-items) messages)}
    effort (assoc :reasoning {:effort effort})
    (seq tools)
    (assoc :tools [{:type "namespace" :name "agent" :description "Agent tools"
                    :tools (mapv (fn [{:keys [name description input-schema]}]
                                   {:type "function" :name name :description description
                                    :parameters input-schema :strict false}) tools)}])))

(defn- request [token! session-id ^String payload]
  (try
    (let [token (token!)]
      (when (or (not (string? token)) (str/blank? token))
        (throw (IllegalArgumentException.)))
      (-> (HttpRequest/newBuilder (URI/create "https://api.openai.com/v1/responses"))
          (.header "Authorization" (str "Bearer " token))
          ;; ChatGPT plan cache routing uses this header, not the body prompt_cache_key.
          (.header "session-id" session-id)
          (.header "Content-Type" "application/json")
          (.header "Accept" "text/event-stream")
          (.POST (HttpRequest$BodyPublishers/ofString payload))
          .build))
    (catch InterruptedException _ (throw (Cancelled.)))
    (catch clojure.lang.ExceptionInfo e
      (let [{:keys [code error category status-code]} (ex-data e)
            status (when (and (integer? status-code) (<= 100 status-code 599)) status-code)
            category (or (#{:Timeout :Transport :RateLimit :Provider :InvalidResponse :Configuration :Internal} category)
                         :Authentication)]
        (throw (failure category status
                        (cond
                          (= :Transport category) "refresh_network_error"
                          (= :Timeout category) "refresh_timeout"
                          (= :RateLimit category) "refresh_rate_limited"
                          (= :Provider category) "refresh_provider_error"
                          (= :InvalidResponse category) "refresh_invalid_response"
                          (= :Configuration category) "credential_storage_error"
                          (or (= :Internal category) (= :refresh-failed error)) "refresh_failed"
                          (#{:invalid-grant :reauthorize :token-expired} error) "token_expired"
                          (= :scope-required error) "chatpass_v2_scope_not_authorized"
                          (or (= :model_not_found code)
                              (#{:not-active :not-connected :unknown-account :session-changed} error))
                          "account_unavailable")))))
    (catch Exception _ (throw (failure :Authentication nil nil)))))

(defn- output-blocks [allowed item]
  (when-not (= "completed" (get item "status" "completed")) (invalid!))
  (case (get item "type")
    "reasoning" []
    "message" (mapv (fn [part]
                      (when-not (and (= "output_text" (get part "type")) (string? (get part "text")))
                        (invalid!))
                      {"text" (get part "text")}) (get item "content"))
    "function_call"
    (let [{:strs [call_id name arguments]} item
          args (json/read-str arguments :extra-data-fn json/on-extra-throw)]
      (when-not (and (= "agent" (get item "namespace" "agent")) (allowed name)
                     (string? call_id) (not (str/blank? call_id)) (map? args))
        (invalid!))
      [{"id" call_id "name" name "args" args}])
    (invalid!)))

(defn- usage [data]
  (when data
    (let [input (get data "input_tokens") cached (get-in data ["input_tokens_details" "cached_tokens"])]
      {:input-tokens input :output-tokens (get data "output_tokens")
       :cached-input-tokens cached :uncached-input-tokens (when (and input cached) (- input cached))
       :reasoning-tokens (get-in data ["output_tokens_details" "reasoning_tokens"])})))

(defn- completed [response allowed deltas items]
  (when-not (and (map? response) (= "completed" (get response "status" "completed"))
                 (nil? (get response "error"))) (invalid!))
  (let [output (get response "output" items)
        content (if (or (contains? response "output") (seq items))
                  (into [] (mapcat #(output-blocks allowed %)) output)
                  [{"text" deltas}])
        text (apply str (keep #(get % "text") content))
        calls (into [] (keep (fn [{:strs [id name args]}] (when id {:id id :name name :args args}))) content)]
    (when (or (and (empty? calls) (str/blank? text))
              (not= (count calls) (count (set (map :id calls))))) (invalid!))
    {:ok? true :text text :content content :tool-calls calls :usage (usage (get response "usage"))
     :stop-reason (if (seq calls) "ToolUse" "Complete")}))

(defn- read-event [^BufferedReader reader]
  (loop [data []]
    (let [line (.readLine reader)]
      (cond
        (nil? line) (throw (failure :Transport nil nil))
        (and (= "" line) (seq data)) (json/read-str (str/join "\n" data) :extra-data-fn json/on-extra-throw)
        (str/starts-with? line "data:") (recur (conj data (subs line 5)))
        :else (recur data)))))

(defn- read-stream [reader allowed emit!]
  (let [text (StringBuilder.)]
    (loop [items []]
      (when (Thread/interrupted) (throw (Cancelled.)))
      (let [{:strs [type delta response item] :as event} (read-event reader)]
        (case type
          "response.output_text.delta"
          (do (when-not (string? delta) (invalid!))
              (.append text ^String delta)
              (emit! {:kind :text-delta :text delta})
              (recur items))
          "response.output_item.done" (recur (conj items item))
          "response.completed" (completed response allowed (str text) items)
          ("response.failed" "response.incomplete" "response.cancelled" "error")
          (throw (provider-failure nil (or (get response "error") (get event "error") event)))
          (if (string? type) (recur items) (invalid!)))))))

(defn- exchange! [token! session-id payload allowed emit!]
  (try
    (when (Thread/interrupted) (throw (Cancelled.)))
    (let [[status stream] (send! (request token! session-id payload))]
      (with-open [reader (BufferedReader. (InputStreamReader. ^InputStream stream StandardCharsets/UTF_8))]
        (if (= 200 status)
          (read-stream reader allowed emit!)
          (throw (provider-failure status (try (get (json/read reader) "error")
                                               (catch Exception _ nil)))))))
    (catch InterruptedException _ (throw (Cancelled.)))
    (catch HttpTimeoutException _ (throw (failure :Timeout nil nil)))
    (catch IOException _ (if (Thread/interrupted) (throw (Cancelled.)) (throw (failure :Transport nil nil))))
    (catch clojure.lang.ExceptionInfo e
      (if (= :model_call_failed (:code (ex-data e))) (throw e) (invalid!)))
    (catch Exception _ (invalid!))))

(defn invoke-task [token! config prompt tools messages emit!]
  (m/sp
    (try
      (let [payload (json/write-str (body config prompt tools messages))
            allowed (set (map :name tools))
            ;; Interrupting JDK 21 send or its InputStream aborts the exchange.
            task (m/via (async/executor m/blk) (exchange! token! (:session-id config) payload allowed emit!))
            result (m/? (m/timeout task 120000))]
        (m/check)
        (when-not result (throw (failure :Timeout nil nil)))
        ;; No tool previews can reach the loop before a successful terminal event.
        (doseq [call (:tool-calls result)] (emit! {:kind :tool-use-done :tool-call call}))
        (emit! (assoc (select-keys result [:usage :stop-reason]) :kind :done))
        (assoc result :model (:model-id config)))
      (catch clojure.lang.ExceptionInfo error
        (let [data (update (ex-data error) :error assoc :model-id (:model-id config))]
          (emit! {:kind :error :error (:error data)})
          (throw (ex-info (ex-message error) data)))))))
