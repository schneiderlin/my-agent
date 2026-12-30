(ns com.zihao.agent-model.chatgpt-responses-test
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [com.zihao.agent-model.baml-agent :as b]
            [com.zihao.agent-model.chatgpt-responses :as responses])
  (:import [java.io ByteArrayInputStream ByteArrayOutputStream]
           [java.net.http HttpRequest]
           [java.util.concurrent Flow$Subscriber]
           [missionary Cancelled]))

(def config
  {:user-id "alice" :provider-source :chatgpt-plan :provider-id "p" :model-id "m"
   :protocol :openai-responses :remote-model "gpt-6.2-sol" :base-url "https://other.invalid"
   :max-output-tokens 1000 :effort "high" :creation-context {:agents-md "repo"}
   :agent-definition {:prompt "frozen" :tools [{:name "read" :description "Read"
                                              :input-schema {"type" "object"}}]}})

(defn- options [catalogue]
  ((b/options-for {:catalogue catalogue}) "session" {:config config}))

(defn- run-task [task]
  (let [p (promise) cancel (task #(deliver p %) #(deliver p %))]
    (try (deref p 3000 ::timeout) (finally (cancel)))))

(defn- request-body [^HttpRequest req]
  (let [out (ByteArrayOutputStream.)]
    (.subscribe (.get (.bodyPublisher req))
                (reify Flow$Subscriber
                  (onSubscribe [_ subscription] (.request subscription Long/MAX_VALUE))
                  (onNext [_ buffer]
                    (let [chunk (byte-array (.remaining buffer))]
                      (.get buffer chunk)
                      (.write out chunk)))
                  (onError [_ e] (throw e))
                  (onComplete [_])))
    (json/read-str (.toString out "UTF-8"))))

(defn- stream [& events]
  [200 (ByteArrayInputStream.
         (.getBytes (apply str (map #(str "data: " (json/write-str %) "\r\n\r\n") events)) "UTF-8"))])

(def call {:type "function_call" :id "fc_item" :call_id "call_1" :namespace "agent"
           :name "read" :arguments "{\"path\":\"a\"}"})
(def done {:type "response.completed" :response {:status "completed" :usage {:input_tokens 11 :output_tokens 3}}})
(def delta {:type "response.output_text.delta" :delta "你好"})

(deftest uploads-and-tool-images-reach-their-own-input-items
  (let [body (atom nil)
        opts (b/options-for {:catalogue {:chatgpt-token! (constantly "secret")}
                             :read-image (fn [user id]
                                           (when (= "alice" user)
                                             (case id
                                               "upload" {:media_type "image/png" :bytes (byte-array [1 2])}
                                               "tool" {:media_type "image/jpeg" :bytes (byte-array [3])}
                                               nil)))})
        run (fn [images? journal]
              (let [tasks (opts "session" {:config (assoc config :supports-images images?)})]
                (run-task ((:round-task tasks) journal (fn [_])))))
        upload {:role :user :text "look" :images [{:id "upload"}]}
        tool {:role :tool :id "call_1" :text "loaded" :images [{:id "tool"}]}]
    (with-redefs [responses/send! (fn [req] (reset! body (request-body req)) (stream delta done))]
      (is (:ok? (run true [upload {:role :assistant :content [{"id" "call_1" "name" "read" "args" {}}]} tool])))
      (is (= [{"type" "input_text" "text" "look"}
              {"type" "input_image" "image_url" "data:image/png;base64,AQI="}]
             (get-in @body ["input" 0 "content"])))
      (is (= {"type" "function_call_output" "call_id" "call_1"
              "output" [{"type" "input_text" "text" "loaded"}
                        {"type" "input_image" "image_url" "data:image/jpeg;base64,Aw=="}]}
             (get-in @body ["input" 2])))
      (is (:ok? (run false [tool])))
      (let [output (get-in @body ["input" 0 "output"])]
        (is (str/includes? output "text-only"))
        (is (not (str/includes? output "view_media"))))
      (is (= :images_not_supported (:code (ex-data (run false [upload])))))
      (is (= :image_unavailable (:code (ex-data (run true [(assoc upload :images [{:id "missing"}])]))))))))

(deftest missing-cache-usage-is-not-a-cache-miss
  (let [opts (options {:chatgpt-token! (constantly "secret")})]
    (doseq [[cached expected] [[nil [nil nil]] [0 [0 11]] [8 [8 3]]]]
      (with-redefs [responses/send! (fn [_] (stream delta (cond-> done cached
                                                           (assoc-in [:response :usage :input_tokens_details :cached_tokens] cached))))]
        (is (= expected ((juxt :cached-input-tokens :uncached-input-tokens)
                         (:usage (run-task ((:round-task opts) [] (fn [_])))))))))))

(deftest cache-routing-follows-the-thread-across-rounds
  (let [sessions (atom [])
        options-for (b/options-for {:catalogue {:chatgpt-token! (constantly "secret")}})]
    (with-redefs [responses/send! (fn [^HttpRequest req]
                                   (swap! sessions conj (.orElse (.firstValue (.headers req) "session-id") nil))
                                   (stream delta done))]
      (doseq [id ["thread-a" "thread-b" "thread-a"]]
        (let [opts (options-for id {:config config})]
          (is (:ok? (run-task ((:round-task opts) [{:role :user :text "hello"}] (fn [_])))))))
      (is (= ["thread-a" "thread-b" "thread-a"] @sessions)))))

(deftest stateless-tool-round-trip-and-compaction
  (let [reads (atom []) requests (atom []) events (atom []) traces (atom [])
        catalogue {:chatgpt-token! (fn [user cfg] (str "secret" (count (swap! reads conj [user cfg]))))}
        opts ((b/options-for {:catalogue catalogue}) "session" {:config config :record-request! #(swap! traces conj %)})
        journal [{:role :user :text "look"}]
        task ((:round-task opts) journal #(swap! events conj %))]
    (is (nil? (:title-task opts)))
    (is (empty? @reads))
    (with-redefs [responses/send!
                  (fn [^HttpRequest req]
                    (let [n (count (swap! requests conj [(str (.uri req)) (.method req)
                                                         (.get (.firstValue (.headers req) "Authorization"))
                                                         (request-body req)]))]
                      (if (= n 1)
                        (stream {:type "response.output_item.done" :item call}
                                (assoc-in done [:response :output] [call]))
                        (stream delta done))))]
      (let [first-round (run-task task)
            history (conj journal {:role :assistant :content (:content first-round)}
                          {:role :tool :id "call_1" :text {:result 42}})
            result (run-task ((:round-task opts) history #(swap! events conj %)))
            summary (run-task ((:summarize-task opts) {:history history :previous "before" :instructions "summarize"
                                                      :retained [{:role :user :text "later"}] :max-summary-tokens 20}))
            [a b c] (map last @requests)]
        (is (= "ToolUse" (:stop-reason first-round)))
        (is (= [{:name "read" :id "call_1" :args {"path" "a"}}] (:tool-calls first-round)))
        (is (= ["你好" "Complete" "m" 11] [(:text result) (:stop-reason result) (:model result)
                                             (get-in result [:usage :input-tokens])]))
        (is (= [:tool-use-done :done :text-delta :done] (mapv :kind @events)))
        (is (= (repeat 3 ["alice" config]) @reads))
        (is (= (mapv #(vector "https://api.openai.com/v1/responses" "POST" (str "Bearer secret" %)) [1 2 3])
               (mapv #(subvec % 0 3) @requests)))
        (is (= ["frozen\n\nrepo" "namespace" "function" "read"]
               [(get a "instructions") (get-in a ["tools" 0 "type"]) (get-in a ["tools" 0 "tools" 0 "type"])
                (get-in a ["tools" 0 "tools" 0 "name"])]))
        (is (= [{"role" "user" "content" "look"}
                {"type" "function_call" "namespace" "agent" "name" "read" "call_id" "call_1" "arguments" (:arguments call)}
                {"type" "function_call_output" "call_id" "call_1" "output" "{\"result\":42}"}]
               (get b "input")))
        (is (= ["你好" "Complete" []] ((juxt :summary :stop-reason :tool-calls) summary)))
        (is (= "summarize" (get c "instructions")))
        (is (not (contains? c "tools")))
        (is (= ["before" "later"] ((juxt #(get % "previous") #(get-in % ["retained" 0 "text"]))
                                    (json/read-str (get-in c ["input" 0 "content"])))))
        (doseq [body [a b c]]
          (is (= "high" (get-in body ["reasoning" "effort"])))
          (is (= [true false] (mapv body ["stream" "store"])))
          (is (not-any? #(contains? body %) ["previous_response_id" "max_output_tokens" "background" "user"])))
        (is (not (str/includes? (pr-str [a b c @events @traces first-round result summary]) "secret")))))))

(deftest reject-unfinished-and-invalid-streams
  (let [opts (options {:chatgpt-token! (constantly "secret")})]
    (doseq [[reply category]
            [[(stream delta) :Transport]
             [(stream delta {:type "response.incomplete"} done) :Provider]
             [(stream delta {:type "error" :code "secret"} done) :Provider]
             [(stream {:type "response.output_item.done" :item call}
                      {:type "response.failed" :response {:error {:code "subscription_sharing_usage_limit_exceeded"
                                                                 :message "secret"}}}) :RateLimit]
             [(stream delta {:type "response.failed" :response {:error {:code "subscription_sharing_usage_unavailable"}}}) :Provider]
             [(stream (assoc-in done [:response :output] [(assoc call :arguments "secret")])) :InvalidResponse]
             [[400 (ByteArrayInputStream. (.getBytes "{\"error\":{\"code\":\"context_length_exceeded\"}}"))] :context-overflow]
             [[401 (ByteArrayInputStream. (.getBytes "secret"))] :Authentication]]]
      (with-redefs [responses/send! (constantly reply)]
        (let [events (atom []) error (run-task ((:round-task opts) [] #(swap! events conj %)))]
          (is (= category (:model/error (ex-data error))))
          (is (not-any? #{:tool-use-done :done} (map :kind @events)))
          (is (not (str/includes? (pr-str [error @events]) "secret"))))))
    (with-redefs [responses/send! (fn [_] (stream (assoc-in done [:response :output] [call])))]
      (is (= :InvalidResponse (:model/error (ex-data (run-task ((:summarize-task opts) {:history []})))))))))

(deftest public-plan-codes-survive-without-provider-or-credential-details
  (doseq [[reply expected]
          [[(stream {:type "response.failed" :response {:error {:code "subscription_sharing_usage_limit_exceeded"
                                                               :message "secret"}}}) "subscription_sharing_usage_limit_exceeded"]
           [[401 (ByteArrayInputStream. (.getBytes "{\"error\":{\"code\":\"token_expired\",\"message\":\"secret\"}}"))] "token_expired"]
           [[429 (ByteArrayInputStream. (.getBytes "{\"error\":{\"type\":\"usage_limit_reached\"}}"))] "usage_limit_reached"]
           [(stream {:type "error" :code "secret"}) "request_failed"]
           [nil "refresh_failed"]]]
    (let [events (atom [])
          opts (options {:chatgpt-token! (fn [_ _] (if reply "secret" (throw (ex-info "secret" {:error :refresh-failed}))))})]
      (with-redefs [responses/send! (constantly reply)]
        (let [error (run-task ((:round-task opts) [] #(swap! events conj %)))]
          (is (= :model_call_failed (:code (ex-data error))))
          (is (= expected (get-in (ex-data error) [:error :chatgpt-code])
                 (get-in @events [0 :error :chatgpt-code])))
          (is (not (str/includes? (pr-str [error @events]) "secret"))))))))

(deftest failed-token-refresh-preserves-safe-retry-facts
  (doseq [[category status reason code retry?]
          [[:Transport nil :network "refresh_network_error" true]
           [:Timeout nil :timeout "refresh_timeout" true]
           [:RateLimit 429 :token-request-failed "refresh_rate_limited" true]
           [:Provider 503 :token-request-failed "refresh_provider_error" true]
           [:Authentication 400 :invalid-grant "token_expired" false]]]
    (let [events (atom [])
          opts (options {:chatgpt-token! (fn [_ _] (throw (ex-info "private" {:category category :status-code status
                                                                               :error reason :token "private"})))})
          error (run-task ((:round-task opts) [] #(swap! events conj %)))
          facts (:error (ex-data error))]
      (is (= [category status code retry?] ((juxt :category :status-code :chatgpt-code :retryable?) facts)))
      (is (= facts (get-in @events [0 :error])))
      (is (not (str/includes? (pr-str [error @events]) "private"))))))

(deftest source-not-model-name-selects-credentials
  (let [reads (atom 0) catalogue {:read-key (fn [_ _] (swap! reads inc) "custom-key")
                                  :chatgpt-token! (fn [_ _] (throw (ex-info "secret" {:token "secret"})))}
        error (run-task ((:round-task (options catalogue)) [] (fn [_])))]
    (is (= :Authentication (:model/error (ex-data error))))
    (is (not (str/includes? (pr-str error) "secret")))
    (is (thrown? clojure.lang.ExceptionInfo (b/model->java catalogue "alice" config "session")))
    (is (zero? @reads))
    (is (= "custom-key" (.api_key (b/model->java catalogue "alice" (assoc config :provider-source :custom) "session"))))))

(deftest cancellation-interrupts-blocked-exchange
  (let [started (promise) result (promise) release (promise)
        opts (options {:chatgpt-token! (constantly "secret")})]
    (with-redefs [responses/send! (fn [_] (deliver started true) @release)]
      (let [cancel (((:round-task opts) [] (fn [_])) #(deliver result %) #(deliver result %))]
        (try
          (is (true? (deref started 3000 false)))
          (cancel)
          (is (instance? Cancelled (deref result 3000 ::timeout)))
          (finally (deliver release (stream))))))))
