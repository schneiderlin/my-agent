(ns com.zihao.my-agent-missionary.service
  "User-bound product operations. Commands and resource reads have separate APIs."
  (:require [clojure.string :as str]
            [missionary.core :as m]
            [com.zihao.agent-session.interface :as session]
            [com.zihao.agent-session-state.interface.chat :as chat]
            [com.zihao.my-agent-missionary.cell-workflow :as cell-workflow]
            [com.zihao.my-agent-missionary.slash-command :as slash-command]
            [com.zihao.my-agent-missionary.thread-create.request-http :as http-request]
            [com.zihao.my-agent-missionary.thread-runtime :as thread-runtime]
            [com.zihao.my-agent-missionary.threads :as threads]))

(defn- fail! [status code]
  (throw (ex-info (name code) {:status status :code code})))

(def frozen-model-label
  "The label a frozen model selection is displayed under; creation owns it."
  threads/frozen-model-label)

(defn thread-labels
  "Chat source ids are Thread ids, so a graph label is that Thread's title. A
   Thread without a title contributes nothing and the graph falls back to the
   id; archived Threads still label the sources they produced."
  [summaries]
  (into {}
        (keep (fn [[id summary]]
                (when-let [title (:title summary)] [id title])))
        summaries))

(defn service
  "Trusted user-id comes from the authenticated host, never request payloads.
   freeze-model! [user-id model-id effort] returns fixed, secret-free config.
   Context RPC completes before creating any Session row.
   :resolve-agent! [user-id agent-id] resolves one private or built-in definition.
   :skill-root is the Server-owned skill package root."
  [{:keys [sessions catalogue runners media freeze-model! resolve-agent! title-task-for
           answer! skill-root enabled-runtimes spaces resolve-execution!] :as deps}]
  (letfn [(metadata! [uid id] ((:metadata-for sessions) uid id))
          (preview [{:keys [agent-id config] :as metadata}]
            ;; A broken reference must not prevent opening history or repairing it.
            (if (and agent-id (:model-id config) (not (:read-only? config)))
              (try (assoc metadata :config (if resolve-execution! (resolve-execution! metadata)
                                             (threads/resolve-execution! deps metadata)))
                   (catch clojure.lang.ExceptionInfo e
                     (if-let [code (:code (ex-data e))]
                       (assoc-in metadata [:config :resolution-error] code)
                       (throw e))))
              metadata))
          (writable! [uid id]
            (let [owned (metadata! uid id)]
              (when (get-in owned [:metadata :config :read-only?])
                (fail! 409 :session_read_only))
              owned))
          (work-thread! [uid id]
            (let [owned (writable! uid id)]
              (when (get-in owned [:summary :hidden?]) (fail! 409 :private_chat))
              owned))
          (runner-query [runner-id op params] (threads/query runners runner-id op params))
          (dsh-preset? [{:keys [config]}]
            (boolean (thread-runtime/dsh-preset-id config)))
          (dsh-supports-images [id {:keys [binding config]}]
            (m/sp
              (true? (:supports_images
                      (m/? (runner-query (:runner-id binding) :agent-capabilities
                                         {:session_id id :workdir (:workdir binding)
                                          :preset_id (thread-runtime/dsh-preset-id config)}))))))
          (dsh-metadata [id metadata]
            (m/sp
              (try
                (assoc-in metadata [:config :supports-images] (m/? (dsh-supports-images id metadata)))
                (catch clojure.lang.ExceptionInfo _ metadata))))
          (message! [uid id {:keys [text image_ids]}]
            (let [metadata (:metadata (writable! uid id))
                  ids (or image_ids [])]
              (when-let [validate! (:validate-input! spaces)] (validate! uid id metadata))
              (when-not (and (or (nil? text) (string? text))
                             (vector? ids) (every? string? ids))
                (fail! 400 :invalid_message))
              (when (and (seq ids) (not (or (dsh-preset? metadata)
                                            (thread-runtime/supports? (:config metadata) :supports-images?)
                                            (get-in (preview metadata) [:config :supports-images]))))
                (fail! 422 :model_images_unsupported))
              {:text (slash-command/expand (:agent-id metadata) (:config metadata) (or text ""))
               :images (mapv #((:describe! media) uid %) ids)}))]
    {:metadata! (fn [uid id] (update (metadata! uid id) :metadata preview))
     :agent-presets-task
     (fn [uid {:keys [runner_id workdir runtime]}]
       (m/sp
         (let [kind (thread-runtime/parse-kind runtime)
               enabled (thread-runtime/enabled-kinds enabled-runtimes)]
           (when-not (and (string? runner_id) (seq runner_id) (string? workdir) (seq workdir)
                          (contains? enabled kind)
                          (thread-runtime/supports? kind :presets?))
             (fail! 400 :invalid_session))
           ((:validate-directory! ((:for-user catalogue) uid)) runner_id workdir)
           (m/? (runner-query runner_id :agent-presets {:workdir workdir :runtime (name kind)})))))
     :create-task
     (fn [uid request]
       (m/sp
         ;; A browser asks for a Thread it will open. The route's contract —
         ;; which fields a body may carry — is a cell, so the parent edge stays
         ;; out of reach: only `spawn_thread` may claim that one Thread created
         ;; another.
         (let [routed (m/? (cell-workflow/step http-request/cell {} {:user-id uid :body request}))
               input (:request routed)
               created (m/? (if (or (:bot_id input) (:machine input))
                              ((:create-task spaces) uid input)
                              (threads/create! {:sessions sessions :catalogue catalogue
                                              :runners runners :freeze-model! freeze-model!
                                              :enabled-runtimes enabled-runtimes
                                              :resolve-agent! resolve-agent!
                                              :skill-root skill-root}
                                             {:user-id uid
                                              :request input})))]
           ;; The wire still names it a session; the Thread vocabulary stops at
           ;; this mapping until the API renames its field.
           {:session_id (:thread-id created)})))
     :submit-task
     (fn [uid id data]
       (m/sp
         (let [message (message! uid id data)]
           (when (seq (:images message))
             (let [metadata (:metadata (metadata! uid id))]
               (when (and (dsh-preset? metadata)
                          (not (m/? (dsh-supports-images id metadata))))
                 (fail! 422 :model_images_unsupported))))
           (m/? ((:send-message! sessions) {:kind :human :session-id id :message message
                                            :consume-annotations? true}))
           {:accepted true})))
     :change-annotation-task
     (fn [uid id op draft]
       (m/sp
         (writable! uid id)
         (m/? ((:change-annotation! sessions) id op draft))))
     :cancel-task
     (fn [uid id turn]
       (m/sp (writable! uid id) (m/? ((:cancel-turn! sessions) id turn))))
     :steer-task
     (fn [uid id turn text]
       (m/sp (writable! uid id) (m/? ((:steer-turn! sessions) id turn text))))
     :retry-task
     (fn [uid id turn round]
       (m/sp (writable! uid id) (m/? ((:retry-round! sessions) id turn round))))
     :resume-task
     (fn [uid id]
       (m/sp (writable! uid id) (m/? ((:resume-execution! sessions) id))))
     :answer-task
     ;; The answer's ownership check is the same metadata read every other
     ;; session command uses, so a foreign or absent id is a 404 before the
     ;; answer path ever looks at the question.
     (fn [uid id data]
       (m/sp (writable! uid id) (answer! id data)))
     :fork-task
     (fn [uid id {:keys [turn_id round_id mode]}]
       (m/sp
         (when (= :sandbox (get-in (work-thread! uid id) [:metadata :config :collaboration :kind]))
           (fail! 409 :sandbox_fork_requires_new_lease))
         (when-not (contains? #{"branch" "regenerate"} mode) (fail! 400 :invalid_fork_mode))
         {:session_id (m/? ((:fork! sessions) uid id
                             {:turn-id turn_id :round-id round_id :mode (keyword mode)}))}))
     :rename-task
     (fn [uid id title]
       (m/sp
         (let [{:keys [binding config]} (:metadata (work-thread! uid id))]
           (when-not (or (nil? title) (string? title)) (fail! 400 :invalid_title))
           (if (= :dsh (thread-runtime/runtime-kind config))
             (let [preset-id (thread-runtime/dsh-preset-id config)]
               (when-not preset-id (fail! 422 :rename_unsupported))
               (when-not (and (string? title) (<= (count title) 1024) (not (str/blank? title)))
                 (fail! 422 :invalid_title))
               (let [{accepted :title :keys [revision]}
                     (m/? (runner-query (:runner-id binding) :agent-rename
                                        {:session_id id :workdir (:workdir binding) :preset_id preset-id :title title}))]
                 (when-not (and (string? accepted) (<= (count accepted) 1024)
                                (not (str/blank? accepted)) (nat-int? revision))
                   (fail! 502 :runner_query_failed))
                 ((:rename-external! sessions) uid id accepted revision)))
             ((:rename! sessions) uid id title))
           {:updated true})))
     :select-model-task
     (fn [uid id {:keys [model_id reasoning_effort]}]
       (m/sp
         (let [{:keys [config]} (:metadata (writable! uid id))]
           (when (thread-runtime/owns-model? config)
             (fail! 422 :model_selection_unsupported))
           (when-not (and (string? model_id) (not (str/blank? model_id)))
             (fail! 422 :invalid_model))
           (when-not (or (nil? reasoning_effort) (string? reasoning_effort))
             (fail! 422 :invalid_effort))
           ((:select-model! sessions) uid id (freeze-model! uid model_id reasoning_effort))
           {:ok true})))
     ;; Thread tags. The vocabulary is the account's own, so no ownership
     ;; predicate is needed beyond the trusted user id for catalog writes; a
     ;; Thread's tag set is a Thread command and keeps the same writability gate
     ;; every other Thread change has.
     :tags! (fn [uid] ((:tags-for sessions) uid))
     :create-tag! (fn [uid data]
                    ((:create-tag! sessions) uid
                     (cond-> {:name (:name data)}
                       (contains? data :color) (assoc :color (:color data)))))
     :update-tag! (fn [uid tag-id data]
                    ((:update-tag! sessions) uid tag-id
                     (cond-> {}
                       (contains? data :name) (assoc :name (:name data))
                       (contains? data :color) (assoc :color (:color data)))))
     :delete-tag! (fn [uid tag-id] ((:delete-tag! sessions) uid tag-id))
     :set-thread-tags! (fn [uid id data]
                         (writable! uid id)
                         ((:set-thread-tags! sessions) uid id (:tag_ids data)))
     :generate-title-task
     (fn [uid id]
       (m/sp
         (work-thread! uid id)
         (let [task (and title-task-for (title-task-for uid id))]
           ;; One stable code for "this account cannot generate titles", because
           ;; the command and the automatic hook offer the same reason.
           (when-not task (fail! 422 :title_model_unavailable))
           (let [title (m/? task)]
             (when-not (and (string? title) (not (str/blank? title)))
               (fail! 502 :invalid_generated_title))
             (let [title (str/trim title)]
               ((:rename! sessions) uid id title)
               {:title title})))))
     :archive-tree! (fn [uid id expected-count]
                      (work-thread! uid id)
                      ((:archive-tree! sessions) uid id expected-count))
     :archive! (fn [uid id archived]
                 (work-thread! uid id)
                 (when-not (boolean? archived) (fail! 400 :invalid_archive))
                 ((:archive! sessions) uid id archived))
     :delete! (fn [uid id]
                (let [scope (get-in (writable! uid id) [:metadata :config :collaboration])
                      result ((:delete! sessions) uid id)]
                  (when (= :sandbox (:kind scope)) (when-let [deleted! (:deleted! spaces)] (deleted! id)))
                  result))
     :query-task
     (fn [uid id {:keys [paths]}]
       (m/sp
         (when-not (and (vector? (or paths [])) (every? string? paths))
           (fail! 400 :invalid_resource_query))
         (let [{:keys [binding config]} (:metadata (metadata! uid id))]
           (when (and (:collaboration config) (not= :native (get-in config [:collaboration :kind])))
             (fail! 403 :sandbox_host_access_denied))
           (m/? (runner-query (:runner-id binding) :resources
                             {:workdir (:workdir binding) :paths (or paths [])})))))
     :flow-for
     (fn [identity key]
       (when-not (and (vector? key) (= 3 (count key)) (map? (nth key 2)))
         (fail! 400 :invalid_resource_key))
       (let [[_ resource params] key
             ;; The host passes the connection identity. A bare user id is the
             ;; owner-only form used by service tests and non-browser callers.
             {:keys [user-id admin?]} (if (map? identity)
                                        {:user-id (:user_id identity)
                                         :admin? (= "admin" (:role identity))}
                                        {:user-id identity :admin? false})
             target (:user-id params)]
         ;; Only a session read can name another account. Ignoring the param on
         ;; other resources would subscribe to the caller's own data under an
         ;; administrator-looking key.
         (when (and target (not= :agent/session resource))
           (fail! 403 :admin_scope_unsupported))
         (case resource
           :triggers/list ((:flow (:triggers deps)) user-id)
           (:items/count :items/list :items/needs :items/detail)
           ((:flow (:items deps)) user-id resource params)
           :spaces/directory ((:directory-flow spaces) user-id)
           :spaces/posts (do (when-not (string? (:space params)) (fail! 400 :invalid_resource_key))
                             ((:posts-flow spaces) user-id (:space params)))
           :spaces/work (let [{:keys [space thread generation]} params]
                          (when-not (every? string? [space thread generation]) (fail! 400 :invalid_resource_key))
                          ((:observe spaces) user-id space thread generation))
           :session/index ((:index-signal-for sessions) user-id)
           :runner/catalogue (:signal ((:for-user catalogue) user-id))
           :agent/turn-events ((:turn-events-for sessions) user-id)
           :agent/user-message-index
           (let [{:keys [session-id before]} params]
             (when-not (or (nil? before) (and (string? before) (seq before)))
               (fail! 400 :invalid_message_cursor))
             (metadata! user-id session-id)
             (session/user-message-index
              (or ((:session-for! sessions) session-id) (fail! 404 :session_not_found)) before))
           :agent/chat
           (let [id (:session-id params)
                 window (or (chat/window (:window params)) (fail! 400 :invalid_chat_window))
                 metadata (preview (:metadata (metadata! user-id id)))
                 runtime (or ((:session-for! sessions) id) (fail! 404 :session_not_found))
                 metadata (cond
                            (dsh-preset? metadata)
                            (m/signal (m/ap (m/amb metadata (m/? (dsh-metadata id metadata)))))

                            (thread-runtime/supports? (:config metadata) :supports-images?)
                            (assoc-in metadata [:config :supports-images] true)

                            :else metadata)]
             (session/observe-chat runtime metadata window))
           :agent/session
           (let [id (:session-id params)
                 ;; The owner's path keeps the ownership predicate. The
                 ;; administrator path must match the requested owner before
                 ;; loading the session's runtime under its own account.
                 read (cond
                        (nil? target) (assoc (metadata! user-id id) :user-id user-id)
                        admin? (let [record ((:metadata-for-any sessions) id)]
                                 (when-not (= target (:user-id record))
                                   (fail! 404 :session_not_found))
                                 record)
                        :else (fail! 403 :admin_required))
                 metadata (preview (:metadata read))
                 runtime (or ((:session-for! sessions) id) (fail! 404 :session_not_found))]
             (m/eduction (map #(cond-> % (= :snapshot (:kind %))
                                       (assoc :metadata metadata)))
                          (:signal runtime)))
           (fail! 404 :resource_not_found))))}))
