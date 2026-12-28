(ns com.zihao.my-agent-web.rf2.ui.details.model
  "Canonical render model for the Missionary-backed thread detail panel.

   The panel reads the live `:agent/session` resource and the durable session
   index row. Only the model and effort can change for a future turn."
  (:require
   [clojure.string :as str]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.my-agent-web.rf2.ui.details.paths :as paths]
   [com.zihao.my-agent-web.rf2.ui.thread-list.model :as picker]))

(def toggle-section-action "details/toggle-section-requested")

(def section-ids
  #{:toolset
    :skills
    :system-prompt
    :agents-md
    :shell-instructions})

(def default-expanded-sections #{})

(defn normalize-id
  [value]
  (cond
    (keyword? value) (name value)
    (string? value) value
    (nil? value) nil
    :else (str value)))

(defn active-thread-id
  [state]
  (normalize-id (:active-thread-id state)))

(defn session-resource
  [state]
  (when-let [thread-id (active-thread-id state)]
    (session/resource state (session/read-key state thread-id))))

(defn index-row
  [state]
  (when-let [thread-id (active-thread-id state)]
    (get-in state [:resources session/index-key :data :sessions thread-id])))

(defn runtime-of
  "Normalize the Thread's runtime descriptor from its frozen config.
   Historical Threads without `:runtime` default to `{:kind :builtin}`."
  [config]
  (let [rt (:runtime config)
        kind (cond
               (keyword? (:kind rt)) (:kind rt)
               (string? (:kind rt)) (keyword (:kind rt))
               :else :builtin)]
    (cond-> {:kind kind}
      (and (= :dsh kind) (string? (:preset-id rt)) (not (str/blank? (:preset-id rt))))
      (assoc :preset-id (:preset-id rt))
      (and (= :agy kind) (string? (:model rt)) (not (str/blank? (:model rt))))
      (assoc :model (:model rt))
      (and (= :agy kind) (string? (:thought-level rt)) (not (str/blank? (:thought-level rt))))
      (assoc :thought-level (:thought-level rt)))))

(defn model-editor [state]
  (let [id (active-thread-id state)
        config (get-in (session-resource state) [:data :metadata :config])
        runtime (runtime-of config)
        current (or (:model-id (index-row state)) (:model-id config))
        draft (get-in state paths/editor-path)]
    ;; External runtimes own their model. A deleted account model still has its
    ;; frozen id, even though it is absent from /api/models.
    (when (and id (session/enabled? state) config (= :builtin (:kind runtime))
               (not (str/blank? current)))
      (if (not= id (:thread-id draft))
        {:open? false}
        (let [options (:model-options (session/presentation-state (select-keys state [:rf2/host :models])))
              selected (or (:model-id draft) current)
              effort (picker/resolved-reasoning-effort options selected
                                                       (or (:effort draft) (when (= selected current) (:effort config))))
              valid? (some? (picker/model-option options selected))]
          {:open? true :pending? (:pending? draft) :failed? (:failed? draft)
           :loading? (:models-loading? state) :load-error? (some? (:models-error state))
           :options options :model-id (when valid? selected) :effort effort
           :efforts (picker/reasoning-effort-options options selected)
           :save? (and valid? (not (:pending? draft)) (not (:models-loading? state))
                       (nil? (:models-error state))
                       (not= [selected effort] [current (normalize-id (:effort config))]))})))))

(defn model-request [state]
  (let [{:keys [save? model-id effort]} (model-editor state)]
    (when save?
      (session/request (active-thread-id state) "model" {:model-id model-id :reasoning-effort effort}))))

(defn resource-presentation
  "Presentation of the live session resource.

   A transport failure keeps the last snapshot usable and marks the panel as
   reconnecting; only an error without a snapshot replaces the panel."
  [resource-state]
  (let [resource (or resource-state {})
        status (:status resource)
        data (:data resource)
        has-data? (some? data)
        error (:error resource)
        display-state (cond
                        (and (= :error status) (not has-data?)) :error
                        (not has-data?) :loading
                        :else :ready)]
    {:status status
     :has-data? has-data?
     :loading? (= :loading display-state)
     :reconnecting? (and (= :error status) has-data?)
     :error (when-not has-data? error)
     :display-state display-state}))

(defn normalize-section-id
  [section]
  (let [section* (cond
                   (keyword? section) section
                   (string? section) (keyword section)
                   :else nil)]
    (when (contains? section-ids section*)
      section*)))

(defn expanded-sections
  [state]
  (set (or (get-in state paths/expanded-sections-path) default-expanded-sections)))

(defn toggle-section
  [state section]
  (if-let [section* (normalize-section-id section)]
    (let [expanded (expanded-sections state)
          next-expanded (if (contains? expanded section*)
                          (disj expanded section*)
                          (conj expanded section*))]
      (assoc-in state paths/expanded-sections-path next-expanded))
    state))

(defn format-tokens
  "Format a token count with one decimal of a thousand, e.g. 118400 -> \"118.4k\".
   Integer math keeps display rounding independent of floating-point drift."
  [tokens]
  (when (and (number? tokens) (not (neg? tokens)))
    (let [tenths (quot (+ (* 2 (long tokens)) 100) 200)]
      (str (quot tenths 10) "." (rem tenths 10) "k"))))

(defn context-percent
  [used limit]
  (when (and (number? used) (number? limit) (pos? limit))
    (* 100.0 (/ (double used) (double limit)))))

(defn context-fill-percent
  [used limit]
  (when-let [percent (context-percent used limit)]
    (min 100.0 percent)))

(defn- text-document
  [value]
  (cond
    (nil? value) nil
    (string? value) (when-not (str/blank? value)
                      {:content value})
    (map? value) (let [content (some-> (:content value) str)]
                   (when-not (str/blank? (str content))
                     {:path (some-> (:path value) str)
                      :content content}))
    :else (let [content (str value)]
            (when-not (str/blank? content)
              {:content content}))))

(defn- visible-sections
  [{:keys [tools skills prompt]}]
  (cond-> #{}
    (seq tools) (conj :toolset)
    (seq skills) (conj :skills)
    (:system prompt) (conj :system-prompt)
    (:agents-md prompt) (conj :agents-md)
    (:shell-instructions prompt) (conj :shell-instructions)))

(defn- skill-view
  [skill]
  (select-keys skill [:name :description :path :scope :source]))

(defn build-render-model
  "Build the canonical view model from the whole re-frame db.

   The session resource is owned by the chat flow connection; opening the
   details drawer only changes local presentation state."
  [state]
  (let [thread-id (active-thread-id state)
        resource-state (session-resource state)
        session-data (:data resource-state)
        row (index-row state)
        metadata (:metadata session-data)
        config (:config metadata)
        runtime (runtime-of config)
        definition (:agent-definition config)
        agent-id (or (:agent-id metadata) (:agent-id row) (:id definition))
        creation-context (:creation-context config)
        tools (vec (map #(select-keys % [:name :description]) (:tools definition)))
        skills (vec (map skill-view (:skills creation-context)))
        prompt {:system (text-document (:prompt definition))
                :agents-md (text-document (:agents-md creation-context))
                :shell-instructions (text-document (:shell-instructions creation-context))}
        binding {:runner-id (or (get-in metadata [:binding :runner-id])
                                (:runner-id row))
                 :workdir (or (get-in metadata [:binding :workdir])
                              (:workdir row))}
        used (get-in session-data [:last-usage :input-tokens])
        limit (:context-window config)
        resource (resource-presentation resource-state)
        session-title (or (:title row) (:title session-data))]
    {:active-thread-id thread-id
     :detail-loaded? (:has-data? resource)
     :resource resource
     :expanded-sections (expanded-sections state)
     :visible-section-ids (visible-sections {:tools tools
                                             :skills skills
                                             :prompt prompt})
     :session {:id thread-id
               :title session-title
               :status (or (:status session-data) (:status row))}
     :agent {:id agent-id
             :name (session/agent-display-name agent-id (:name definition))}
     :runtime runtime
     :binding binding
     :model-editor (model-editor state)
     :model {:id (or (:model-id row) (:model-id config))
             :label (or (:model-label row) (:name config) (:remote-model config) (:model-id config))
             :effort (:effort config)
             :max-output-tokens (:max-output-tokens config)}
     :context {:used used
               :limit limit
               :percent (context-percent used limit)
               :fill-percent (context-fill-percent used limit)
               :used-label (format-tokens used)
               :limit-label (format-tokens limit)}
     :statistics (cond-> (:statistics session-data)
                   (some? (get-in session-data [:statistics :input-tokens]))
                   (assoc :last-request-input-tokens used))
     :tools tools
     :skills skills
     :prompt prompt}))
