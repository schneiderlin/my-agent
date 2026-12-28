(ns com.zihao.agent-rf2-chat-surface.ui.thread-title.model
  (:require
   [clojure.string :as str]
   [com.zihao.agent-rf2-chat-surface.command-model :as command]
   [com.zihao.agent-rf2-chat-surface.model :as chat-model]
   [com.zihao.agent-rf2-chat-surface.host.intent :as host-intent]
   [com.zihao.agent-rf2-chat-surface.host.model :as host]
   [com.zihao.agent-rf2-chat-surface.ui.thread-title.paths :as paths]))

(def start-edit-action "thread-title/start-edit")
(def set-draft-action "thread-title/set-draft")
(def cancel-edit-action "thread-title/cancel-edit")
(def submit-edit-action "thread-title/submit-edit")
(def generate-title-action "thread-title/generate-title")
(def unarchive-action "thread-title/unarchive")

(def default-state
  {:edit nil
   :generate nil
   :last-intent nil})

(defn normalize-id
  [value]
  (cond
    (keyword? value) (name value)
    (string? value) value
    (nil? value) nil
    :else (str value)))

(defn input-value
  [value]
  (if (string? value)
    value
    ""))

(defn blank->nil
  [value]
  (let [value* (some-> value normalize-id str/trim)]
    (when-not (str/blank? value*)
      value*)))

(defn normalize-edit
  [edit]
  (when (map? edit)
    {:thread-id (normalize-id (:thread-id edit))
     :draft (input-value (:draft edit))
     :saving? (boolean (:saving? edit))
     :error (:error edit)}))

(defn module-state
  [state]
  (let [missing ::missing
        local-root (get-in state paths/root-path missing)
        local (merge default-state
                     (when-not (= missing local-root)
                       (or local-root {})))
        local-edit (if (= missing local-root)
                     missing
                     (:edit local))]
    (assoc local :edit (normalize-edit local-edit))))

(defn active-thread-id
  [state]
  (chat-model/current-active-thread-id state))

(defn active-thread
  [state]
  (chat-model/resolved-active-thread state))

(defn unarchive-intent
  [state thread-id]
  (when (and (= thread-id (active-thread-id state))
             (true? (:archived? (active-thread state))))
    (host-intent/unarchive-thread state
      {:source :thread-title :action unarchive-action :thread-id thread-id})))

(defn unarchiving?
  [state thread-id]
  (= :pending (get-in state (conj (command/status-path {:action unarchive-action
                                                       :thread-id thread-id}) :state))))

(defn- update-local
  [state f & args]
  (paths/assoc-root state (apply f (module-state state) args)))

(defn editing-thread?
  [state thread-id]
  (let [thread-id (normalize-id thread-id)
        edit (:edit (module-state state))]
    (and (some? thread-id)
         (map? edit)
         (= thread-id (:thread-id edit)))))

(defn generating-thread?
  [state thread-id]
  (let [thread-id (normalize-id thread-id)
        generate (:generate (module-state state))]
    (and (some? thread-id)
         (map? generate)
         (= thread-id (:thread-id generate))
         (= :pending (:status generate)))))

(defn start-edit
  [state thread-id current-title]
  (if-let [thread-id (blank->nil thread-id)]
    (update-local state assoc
                  :edit {:thread-id thread-id
                         :draft (input-value current-title)
                         :saving? false
                         :error nil})
    state))

(defn set-draft
  [state value]
  (update-local state
                (fn [local]
                  (assoc local :edit
                         (assoc (or (normalize-edit (:edit local))
                                    {:thread-id (active-thread-id state)
                                     :draft ""
                                     :saving? false
                                     :error nil})
                                :draft (input-value value)
                                :error nil)))))

(defn cancel-edit
  [state thread-id]
  (let [thread-id (normalize-id thread-id)]
    (if (or (nil? thread-id)
            (editing-thread? state thread-id))
      (update-local state assoc :edit nil)
      state)))

(defn- failure-message
  [error fallback]
  (or (:message error)
      (get-in error [:response-body :error])
      fallback))

(defn mark-save-failed
  [state thread-id message]
  (if (editing-thread? state thread-id)
    (update-local state update :edit
                  #(assoc (or (normalize-edit %) {})
                          :saving? false
                          :error message))
    state))

(defn- mark-save-started
  [state thread-id]
  (if (editing-thread? state thread-id)
    (update-local state update :edit
                  #(assoc (or (normalize-edit %) {})
                          :saving? true
                          :error nil))
    state))

(defn- record-intent
  [state intent]
  (update-local state assoc :last-intent intent))

(defn submit-key?
  [key]
  (or (nil? key)
      (= "Enter" key)))

(defn escape-key?
  [key]
  (= "Escape" key))

(defn ignored-submit-key?
  [key]
  (and (some? key)
       (not (submit-key? key))
       (not (escape-key? key))))

(defn rename-command-intent
  [state thread-id key]
  (when (submit-key? key)
    (let [thread-id (or (blank->nil thread-id)
                        (blank->nil (active-thread-id state)))
          edit (:edit (module-state state))
          title (:draft edit)]
      (when (and thread-id
                 (editing-thread? state thread-id)
                 (not (:saving? edit))
                 (string? title))
        (host-intent/rename-thread state
                                   {:source :thread-title
                                    :action submit-edit-action
                                    :thread-id thread-id
                                    :title title})))))

(defn submit-requested
  [state thread-id key]
  (cond
    (escape-key? key)
    (cancel-edit state thread-id)

    (ignored-submit-key? key)
    state

    :else
    (let [thread-id (or (blank->nil thread-id)
                        (blank->nil (active-thread-id state)))
          edit (:edit (module-state state))]
      (cond
        (nil? thread-id)
        (mark-save-failed state thread-id "No thread selected.")

        (not (editing-thread? state thread-id))
        state

        (:saving? edit)
        state

        (not (string? (:draft edit)))
        (mark-save-failed state thread-id "Thread title is required.")

        :else
        (let [intent (rename-command-intent state thread-id key)]
          (if intent
            (-> state
                (mark-save-started thread-id)
                (record-intent intent))
            (mark-save-failed state thread-id "Renaming is not available for this host.")))))))

(defn submit-succeeded
  [state {:keys [intent]}]
  (let [thread-id (or (:thread-id intent)
                      (get-in intent [:path-params :id]))
        title (or (:title intent)
                  (get-in intent [:input "title"]))]
    (-> state
        (chat-model/apply-thread-title thread-id title)
        (cancel-edit thread-id))))

(defn submit-failed
  [state {:keys [intent error]}]
  (let [thread-id (or (:thread-id intent)
                      (get-in intent [:path-params :id])
                      (active-thread-id state))]
    (mark-save-failed state
                      thread-id
                      (failure-message error "Unable to rename thread."))))

(defn generate-title-intent
  [state thread-id]
  (when (and (blank->nil thread-id)
             (not= :pending (get-in (module-state state) [:generate :status])))
    (host-intent/generate-thread-title state
      {:source :thread-title :action generate-title-action :thread-id thread-id})))

(defn generate-title-requested
  [state thread-id]
  (if-let [thread-id (blank->nil thread-id)]
    (if-let [intent (generate-title-intent state thread-id)]
      (-> state
          (update-local assoc :generate {:thread-id thread-id :status :pending :error nil})
          (record-intent intent))
      state)
    state))

(defn generate-title-succeeded
  [state {:keys [intent result]}]
  (-> state
      (chat-model/apply-thread-title (:thread-id intent) (:title result))
      (update-local assoc :generate nil)))

(defn generate-title-failed
  [state {:keys [intent]}]
  (update-local state assoc :generate {:thread-id (:thread-id intent) :status :error
                                       :error :thread/title-generation-failed}))

(defn- find-workdir
  [workdirs workdir-id]
  (some #(when (= (normalize-id (:id %)) (normalize-id workdir-id)) %)
        (vec (or workdirs []))))

(defn- workdir-label
  [workdir]
  (or (:name workdir)
      (:path workdir)
      (:id workdir)))

(defn- behavior-tags
  [thread]
  (vec (or (get-in thread [:metadata :behaviors :requested-tags])
           [])))

(defn build-render-model
  [state]
  (let [thread-id (active-thread-id state)
        thread (active-thread state)
        workdirs (vec (or (:workdirs state) []))
        workdir (find-workdir workdirs (chat-model/thread-workdir-id thread))
        edit (:edit (module-state state))
        editing? (and thread-id (= thread-id (:thread-id edit)))
        saving? (and editing? (boolean (:saving? edit)))
        error (when editing? (:error edit))
        generate (:generate (module-state state))
        generate-thread-id (:thread-id generate)
        generating? (and thread-id (= thread-id generate-thread-id) (= :pending (:status generate)))
        generate-error (when (and thread-id (= thread-id generate-thread-id)) (:error generate))]
    {:active-thread-id thread-id
     :active-thread thread
     :workdirs workdirs
     :title (:title thread)
     ;; Raw epoch milliseconds; the view formats them for display.
     :updated-at (:updated-at thread)
     :message-count (:message-count thread)
     :workdir-label (workdir-label workdir)
     :behavior-tags (behavior-tags thread)
     :rename-supported? (and (not (:hidden? thread)) (host/capability? state :rename-thread))
     :can-unarchive? (boolean (unarchive-intent state thread-id))
     :unarchiving? (unarchiving? state thread-id)
     :generate-title-supported? (and (not (:hidden? thread)) (host/capability? state :generate-thread-title))
     :edit edit
     :editing? (boolean editing?)
     :draft (if editing? (:draft edit) "")
     :saving? (boolean saving?)
     :error error
     :generating? (boolean generating?)
     :generate-error generate-error
     :data-state (cond
                   (nil? thread-id) "empty"
                   saving? "saving"
                   generating? "generating"
                   generate-error "generate-error"
                   error "error"
                   editing? "editing"
                   :else "ready")
     :last-intent (:last-intent (module-state state))}))
