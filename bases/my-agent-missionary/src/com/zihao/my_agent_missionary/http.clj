(ns com.zihao.my-agent-missionary.http
  "JSON product boundary. Async commands complete on durable acceptance, not execution."
  (:require [com.zihao.agent-account.interface :as auth-http]
            [com.zihao.my-agent-missionary.json :as json]
            [com.zihao.my-agent-missionary.lite :as lite]
            [com.zihao.my-agent-missionary.runner-plugins :as runner-plugins]
            [com.zihao.my-agent-missionary.spaces.http :as space-http]
            [clojure.data.json :as data-json]
            [clojure.string :as str])
  (:import [java.io InputStream]))

(def response json/response)

(defn error-response [error]
  (let [{:keys [status code limit message]} (ex-data error)
        status (or status
                   (case code
                     (:session_not_found :turn_not_found :round_not_found :runner_not_found
                      :provider_not_found :model_not_found :tag_not_found) 404
                     :pending_queue_full 429
                     (:account_disabled :not_space_creator :compute_revoked) 403
                     (:unknown_space :unknown_member :unknown_bot :unknown_thread) 404
                     (:invalid_request :invalid_text :invalid_avatar :invalid_bot_settings :unsupported_execution
                      :ineligible_thread :history_confirmation_required) 422
                     (:already_linked :bot_not_in_space :sandbox_required :subscription_revoked :compute_unavailable :sandbox_unavailable
                      :archive_tree_changed :session_read_only) 409
                     (:invalid_provider :invalid_model :invalid_model_fields
                      :invalid_credential :invalid_effort :user_required :invalid_tag
                      :invalid_steer :steer_unsupported) 422
                     (:retry_conflict :fork_conflict :session_deleted :execution_held
                      :session_stopping :session_recovery_required :session_busy :session_exists :session_binding_conflict
                      :fork_incomplete_round :fork_incomplete_tools :provider_credential_missing
                      :runner_offline :runner_directory_not_allowed :tool_result_conflict
                      :tag_exists :tag_limit_reached :steer_unavailable) 409
                     500))]
    (response status {:error (cond-> {:code (if (or (< status 500) (= code :runner_query_failed))
                                             (or code :invalid_request) :internal_error)}
                              limit (assoc :limit limit)
                              ;; A handler may supply learner-facing text for a
                              ;; client-side rejection. Never leak internals.
                              (and message (< status 500)) (assoc :message message))})))

(defn- fail! [status code]
  (throw (ex-info (name code) {:status status :code code})))

(defn- read-json-object
  "Read one bounded JSON object, parsing its keys with `key-fn`."
  [request limit key-fn]
  (when-not (str/starts-with? (get-in request [:headers "content-type"] "") "application/json")
    (fail! 415 :json_required))
  (let [body (:body request)
        raw (cond (string? body) body
                  (instance? InputStream body)
                  (let [bytes (.readNBytes ^InputStream body (inc limit))]
                    (when (> (alength bytes) limit) (fail! 413 :request_too_large))
                    (String. bytes "UTF-8"))
                  (nil? body) "{}"
                  :else (fail! 400 :invalid_request))]
    (when (> (count raw) limit) (fail! 413 :request_too_large))
    (try
      (let [data (data-json/read-str raw :key-fn key-fn :extra-data-fn data-json/on-extra-throw)]
        (when-not (map? data) (fail! 400 :invalid_request)) data)
      (catch clojure.lang.ExceptionInfo e (throw e))
      (catch Exception _ (fail! 400 :invalid_json)))))

(defn input
  "Read one bounded JSON object at the HTTP boundary."
  [request limit]
  (read-json-object request limit keyword))

(defn input-kebab
  "Read one bounded JSON object whose keys, at every depth, are kebab-case
   keywords.

   Requests that carry a shared `.cljc` value use this: the learning answer is
   an `agent-learning.schema` map, so the parsed payload must already have the
   shape that code reads instead of a parallel snake_case keyword variant. It is
   also the inverse of the browser's `wire/encode-value`, which is what produced
   the body."
  [request limit]
  (read-json-object request limit #(keyword (str/replace % "_" "-"))))

(defn- coverage-source-id
  "One `source-id` from a query string, decoded once.

   A Thread id may contain `+`, and a query string decodes `+` as a space, so the
   literal plus is restored the way the session paths do it."
  [request]
  (let [query (or (:query-string request) "")
        [_ value] (re-find #"(?:^|&)source-id=([^&]*)" query)]
    (when-not (and value (not= "" value))
      (fail! 400 :invalid_request))
    (try
      (java.net.URLDecoder/decode (str/replace value "+" "%2B") "UTF-8")
      (catch IllegalArgumentException _ (fail! 400 :invalid_request)))))

(defn- ids! [data fields]
  (doseq [field fields]
    (when-not (and (integer? (get data field)) (<= 0 (get data field)))
      (fail! 400 :invalid_execution_identity)))
  data)

(defn- respond-error! [{:keys [uri request-method]} respond ^Throwable error]
  (let [{:keys [status] :as result} (error-response error)]
    (when (and (= :post request-method) (= "/api/sessions" uri) (<= 500 status))
      (let [^java.io.PrintWriter writer *err*]
        (locking writer
          (.println writer (str "[http] POST /api/sessions failed: status=" status
                                " code=" (pr-str (:code (ex-data error)))))
          (.printStackTrace error writer)
          (.flush writer))))
    (respond result)))

(defn handler
  "host supplies :accounts, :product, :media, optional :model-handler, a
   :static-response for the same-origin app shell, the tag palette, and socket
   response functions. No client actor/user-id is forwarded into capabilities."
  [{:keys [accounts product media preferences agent-directory runtimes model-handler admin-handler graph-snapshot
           graph-settings graph-extraction tag-colors static-response browser-socket-response
           runner-socket-response plugin-catalogue catalogue runners spaces] :as host}
   request respond _raise]
  (try
    (let [{:keys [uri request-method]} request]
      (cond
        (= uri "/health") (respond (response 200 {:status "ok"}))
        (str/starts-with? uri "/runner-plugins/")
        (respond (or (runner-plugins/download-response plugin-catalogue uri request-method)
                     (response 404 {:error {:code :not_found}})))
        (contains? #{"/lite" "/lite/live.js" "/lite/updates" "/lite/sign-in" "/lite/retry"} uri)
        (lite/handler host request respond error-response)
        :else
        (if-let [auth-response (auth-http/handler accounts request)]
          (respond auth-response)
          (cond
            (= uri "/api/runner/ws")
            (respond (runner-socket-response request))
            (and (= :put request-method) (str/starts-with? uri "/api/runner/results/"))
            (let [{:keys [runner_id]} (auth-http/runner-identity! accounts request)
                  upload-id (subs uri (count "/api/runner/results/"))
                  length (some-> (get-in request [:headers "content-length"]) parse-long)]
              (respond ((get-in host [:sessions :receive-upload!]) runner_id upload-id length (:body request))))
            ;; The browser app shell is public: only identity-bound /api
            ;; paths below require a session.
            (and static-response (not (str/starts-with? uri "/api/")))
            (respond (or (static-response request)
                         (response 404 {:error {:code :not_found}})))
            :else
            (let [uid (:user_id (auth-http/browser-identity! accounts request))
                  [_ id action] (re-matches #"/api/sessions/([^/]+)(?:/([^/]+))?" uri)
                  [_ tag-id] (re-matches #"/api/tags/([^/]+)" uri)
                  [_ agent-id] (re-matches #"/api/agents/([^/]+)" uri)
                  [_ plugin-runner] (re-matches #"/api/runners/([a-zA-Z0-9_-]+)/plugins" uri)
                  id (when id
                       (try
                         ;; URI path segments preserve literal +; form decoding does not.
                         (java.net.URLDecoder/decode (str/replace id "+" "%2B") "UTF-8")
                         (catch IllegalArgumentException _ (fail! 400 :invalid_request))))
                  tag-id (when tag-id
                           (try
                             (java.net.URLDecoder/decode (str/replace tag-id "+" "%2B") "UTF-8")
                             (catch IllegalArgumentException _ (fail! 400 :invalid_request))))
                  options-response! (fn [result]
                                      (when (and (:options-changed! spaces) (not= :get request-method)
                                                 (<= 200 (:status result) 299))
                                        ((:options-changed! spaces) uid))
                                      (respond result))
                  task! (fn [status task]
                          (task #(respond (response status %)) #(respond-error! request respond %)))]
              (when-not (contains? #{:get :head} request-method)
                (auth-http/require-origin! accounts request))
              (cond
                (= uri "/api/flow") (respond (browser-socket-response request))
                (and (:triggers host) (= :post request-method) (= uri "/api/triggers/commands"))
                (respond (response 200 ((:command! (:triggers host)) uid (input-kebab request 65536))))
                (and (:items host) (= :post request-method) (= uri "/api/items/commands"))
                (respond (response 200 ((:command! (:items host)) uid (input-kebab request 524288))))
                (and spaces (= :get request-method) (= uri "/api/spaces"))
                (respond (response 200 (space-http/directory host uid)))
                (and spaces (= :post request-method) (= uri "/api/spaces/read"))
                (respond (response 200 ((:detail spaces) uid (input-kebab request 4096))))
                (and spaces (= :get request-method) (str/starts-with? uri "/api/spaces/avatars/"))
                (if-let [image ((:avatar spaces) uid (subs uri (count "/api/spaces/avatars/")))]
                  (respond {:status 200 :headers {"Content-Type" "image/webp" "Cache-Control" "private, no-store"
                                                  "X-Content-Type-Options" "nosniff"}
                            :body (java.io.ByteArrayInputStream. image)})
                  (fail! 404 :not_found))
                (and spaces (= :post request-method) (= uri "/api/spaces/avatars"))
                (let [data (input-kebab request 1700000)]
                  (when-not (#{"set-avatar" "save-bot" "create-space"} (:op data)) (fail! 400 :invalid_request))
                  (respond (response 200 (space-http/command! spaces uid data))))
                (and spaces (= :post request-method) (= uri "/api/spaces/commands"))
                (respond (response 200 (space-http/command! spaces uid (input-kebab request 196608))))
                (and spaces (= :post request-method) (= uri "/api/spaces/private"))
                (let [{:keys [bot]} (input request 8192)]
                  (when-not (string? bot) (fail! 400 :invalid_request))
                  (task! 201 ((:private-task spaces) uid bot)))
                ;; The administrator console owns these /api/admin/* paths;
                ;; the account authority above handles account-token routes.
                (and admin-handler (str/starts-with? uri "/api/admin/"))
                (respond (or (admin-handler uid request)
                             (response 404 {:error {:code :not_found}})))
                (and (= uri "/api/preferences") (= :get request-method))
                (respond (response 200 ((:read! preferences) uid)))
                (and plugin-catalogue (= uri "/api/plugins") (= :get request-method))
                (respond (response 200 (:list plugin-catalogue)))
                (and plugin-catalogue plugin-runner (contains? #{:get :post} request-method))
                (let [install? (= :post request-method)]
                  (task! 200 (runner-plugins/runner-task catalogue runners plugin-catalogue uid plugin-runner
                               (if install? :plugin-install :plugin-status)
                               (when install? (:plugin_id (input request 4096))))))
                (and (= uri "/api/preferences") (= :patch request-method))
                (respond (response 200 ((:update! preferences) uid (input request 4096))))
                (and (= uri "/api/runtime") (= :get request-method))
                (respond (response 200 (cond-> {:transport "missionary" :flow_url "/api/flow"
                                               :runner_protocol 2 :sessions_url "/api/sessions"
                                               :images_url "/api/uploads/image" :chat_window 2
                                               :runtimes (or runtimes ["builtin"])}
                                        agent-directory (assoc :agent_directory true)
                                        (:search host) (assoc :global_search true)
                                        (:items host) (assoc :items true)
                                        (:triggers host) (assoc :triggers true)
                                        spaces (assoc :spaces true)
                                        plugin-catalogue (assoc :runner_plugins true))))
                (and agent-directory (= uri "/api/agents") (= :get request-method))
                (respond (response 200 ((:list! agent-directory) uid)))
                (and agent-directory (= uri "/api/agents") (= :post request-method))
                (options-response! (response 201 {:agent ((:create! agent-directory) uid (input request 131072))}))
                (and agent-directory agent-id (= :put request-method))
                (options-response! (response 200 {:agent ((:update! agent-directory) uid agent-id (input request 131072))}))
                (and agent-directory agent-id (= :delete request-method))
                (do ((:delete! agent-directory) uid agent-id)
                    (options-response! (response 200 {:deleted true})))
                ;; The account's knowledge graph as the browser read model. Read
                ;; only: extraction is not part of this surface yet, and a host
                ;; without graph support keeps the path unknown.
                (and graph-snapshot (= uri "/api/graph") (= :get request-method))
                (respond (response 200 (graph-snapshot uid)))
                ;; Which model extracts and what a finished run cost: Server
                ;; product state beside the graph, never inside its folder.
                (and graph-settings (= uri "/api/graph/models") (= :get request-method))
                (respond (response 200 ((:slots graph-settings) uid)))
                (and graph-settings (= uri "/api/graph/models") (= :put request-method))
                (let [data (input request 4096)]
                  (respond (response 200 ((:save-slots! graph-settings) uid
                                          {:extractor (:extractor_model_id data)
                                           :auditor (:auditor_model_id data)}))))
                ;; Extraction: start, stop and retry one source, and the one
                ;; shape every reader sees. The live registry and the terminal
                ;; ledger are one list here because they are one entity
                ;; (`com.zihao.agent-graph.interface/extraction-schema`); a client
                ;; never has to know which side of a run it is looking at.
                (and graph-extraction (= uri "/api/graph/extract") (= :post request-method))
                (respond (response 200 ((:extract! graph-extraction) uid (input request 4096))))
                (and graph-extraction (= uri "/api/graph/abort") (= :post request-method))
                (respond (response 200 ((:abort! graph-extraction) uid (input request 4096))))
                (and graph-extraction (= uri "/api/graph/retry") (= :post request-method))
                (respond (response 200 ((:retry! graph-extraction) uid (input request 4096))))
                (and graph-extraction (= uri "/api/graph/status") (= :get request-method))
                (respond (response 200 ((:status graph-extraction) uid)))
                ;; One source's coverage, the Thread page's read. One source per
                ;; request on purpose: answering it for all of them would read
                ;; every Thread's transcript.
                (and graph-extraction (= uri "/api/graph/coverage") (= :get request-method))
                (respond (response 200 ((:coverage graph-extraction) uid
                                        (coverage-source-id request))))
                ;; One account's private tag vocabulary. The Server owns the
                ;; palette so every client renders the same color keys.
                (and (= uri "/api/tags") (= :get request-method))
                (respond (response 200 {:tags ((:tags! product) uid)
                                        :colors tag-colors}))
                (and (= uri "/api/tags") (= :post request-method))
                (respond (response 201 {:tag ((:create-tag! product) uid (input request 4096))}))
                (and tag-id (= :patch request-method))
                (respond (response 200 {:tag ((:update-tag! product) uid tag-id
                                             (input request 4096))}))
                (and tag-id (= :delete request-method))
                (let [{:keys [thread-ids]} ((:delete-tag! product) uid tag-id)]
                  (respond (response 200 {:deleted true :thread_ids (or thread-ids [])})))
                (and (= uri "/api/sessions") (= :post request-method))
                (task! 201 ((:create-task product) uid (input request 65536)))
                (and (= uri "/api/agent-presets") (= :post request-method))
                (task! 200 ((:agent-presets-task product) uid (input request 8192)))
                (and (= uri "/api/uploads/image") (= :post request-method))
                (respond (response 201 ((:upload! media) uid (input request (* 15 1024 1024)))))
                (and (= :get request-method) (re-matches #"/api/images/[^/]+" uri))
                (let [image ((:read! media) uid (subs uri (count "/api/images/")))]
                  (respond {:status 200 :headers {"content-type" (:media_type image)
                                                 "cache-control" "private, max-age=31536000, immutable"
                                                 "x-content-type-options" "nosniff"}
                            :body (:bytes image)}))
                id
                (case [request-method action]
                  [:get nil] (respond (response 200 ((:metadata! product) uid id)))
                  [:delete nil] (do ((:delete! product) uid id) (respond (response 200 {:deleted true})))
                  [:post "messages"] (task! 202 ((:submit-task product) uid id (input request 65536)))
                  [:put "annotations"] (task! 200 ((:change-annotation-task product) uid id
                                                     :save-annotation (input-kebab request 65536)))
                  [:delete "annotations"] (task! 200 ((:change-annotation-task product) uid id
                                                        :delete-annotation (input-kebab request 4096)))
                  [:post "cancel"] (let [data (ids! (input request 4096) [:turn_id])]
                                     (task! 200 ((:cancel-task product) uid id (:turn_id data))))
                  [:post "steer"] (let [{:keys [turn_id text]} (ids! (input request 65536) [:turn_id])]
                                    (when-not (and (string? text) (not (str/blank? text)))
                                      (fail! 422 :invalid_steer))
                                    (task! 202 ((:steer-task product) uid id turn_id text)))
                  [:post "retry"] (let [data (ids! (input request 4096) [:turn_id :round_id])]
                                    (task! 202 ((:retry-task product) uid id (:turn_id data) (:round_id data))))
                  [:post "resume"] (task! 202 ((:resume-task product) uid id))
                  ;; The answer body is a shared `agent-learning.schema` value,
                  ;; so its keys are read as kebab keywords rather than the
                  ;; snake_case keywords the other routes use.
                  [:post "answers"] (task! 200 ((:answer-task product) uid id
                                               (input-kebab request 65536)))
                  [:post "fork"] (task! 201 ((:fork-task product) uid id
                                             (ids! (input request 4096) [:turn_id :round_id])))
                  [:post "rename"] (task! 200 ((:rename-task product) uid id (:title (input request 65536))))
                  [:post "model"] (task! 200 ((:select-model-task product) uid id (input request 4096)))
                  [:post "generate-title"] (task! 200 ((:generate-title-task product) uid id))
                  [:post "archive"] (do ((:archive! product) uid id (:archived (input request 4096)))
                                          (respond (response 200 {:updated true})))
                  [:post "archive-tree"] (let [total (:total (input request 4096))]
                                           (when-not (and (integer? total) (> total 1)) (fail! 400 :invalid_archive))
                                           ((:archive-tree! product) uid id total)
                                           (respond (response 200 {:updated true})))
                  ;; A Thread's tag set is one replacement of its membership; the
                  ;; account vocabulary above owns the tag rows themselves.
                  [:put "tags"] (let [{:keys [tag-ids]} ((:set-thread-tags! product) uid id
                                                        (input request 65536))]
                                  (respond (response 200 {:tag_ids (or tag-ids [])})))
                  [:post "resources"] (task! 200 ((:query-task product) uid id (input request 65536)))
                  (respond (response 405 {:error {:code :method_not_allowed}})))
                model-handler (options-response! (or (model-handler uid request) (response 404 {:error {:code :not_found}})))
                :else (respond (response 404 {:error {:code :not_found}}))))))))
    (catch Exception error (respond-error! request respond error))))
