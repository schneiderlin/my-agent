(ns com.zihao.agent-rf2-chat-surface.ui.thread-selector.model
  (:require [clojure.string :as str]
            [com.zihao.agent-session-state.interface :as session-state]
            [com.zihao.agent-rf2-chat-surface.command-model :as command-model]
            [com.zihao.agent-rf2-chat-surface.host.intent :as host-intent]
            [com.zihao.agent-rf2-chat-surface.host.model :as host]
            [com.zihao.agent-rf2-chat-surface.ui.composer.reference :as reference]
            [com.zihao.agent-rf2-chat-surface.ui.thread-title.model :as title-model]
            [com.zihao.agent-rf2-chat-surface.session.model :as session-model]
            [com.zihao.agent-rf2-chat-surface.model :as chat-model]))

(def select-action "thread-selector/select")
(def create-action "thread-selector/create")
(def delete-action "thread-selector/delete")
(def archive-action "thread-selector/archive")
(def copy-id-action "thread-selector/copy-id")
(def copy-reference-action "thread-selector/copy-reference")
(def set-title-filter-action "thread-selector/set-title-filter")
(def set-workdir-filter-action "thread-selector/set-workdir-filter")
(def toggle-group-action "thread-selector/toggle-group")
(def create-in-group-action "thread-selector/create-in-group")
(def set-tag-filter-action "thread-selector/set-tag-filter")
(def toggle-tag-filter-action "thread-selector/toggle-tag-filter")
(def open-tag-editor-action "thread-selector/open-tag-editor")
(def close-tag-editor-action "thread-selector/close-tag-editor")
(def set-tag-draft-action "thread-selector/set-tag-draft")
(def set-tag-color-action "thread-selector/set-tag-color")
(def create-tag-action "thread-selector/create-tag")
(def toggle-thread-tag-action "thread-selector/toggle-thread-tag")
(def begin-tag-rename-action "thread-selector/begin-tag-rename")
(def cancel-tag-rename-action "thread-selector/cancel-tag-rename")
(def set-tag-rename-draft-action "thread-selector/set-tag-rename-draft")
(def rename-tag-action "thread-selector/rename-tag")
(def request-tag-delete-action "thread-selector/request-tag-delete")
(def cancel-tag-delete-action "thread-selector/cancel-tag-delete")
(def delete-tag-action "thread-selector/delete-tag")

(def title-filter-path [:ui :thread-filter-title])
(def workdir-filter-path [:ui :thread-filter-workdir-id])
;; The filter is a secondary control, so it defaults to empty rather than to a
;; always-visible chip row.
(def tag-filter-path [:ui :thread-filter-tag-ids])
;; The account's vocabulary and the Server's palette. Both are read once by the
;; shell: only this client writes them, so a live subscription would add a
;; second authority for no gain.
(def tag-catalogue-path [:ui :tag-catalogue])
(def tag-colors-path [:ui :tag-colors])
(def tag-editor-path [:ui :thread-tag-editor])
(def group-expanded-path [:ui :thread-group-expanded])
;; Which Threads a person opened, per folder group. Absent means "the tree
;; picked the default": the branch holding the open Thread. Once a person
;; toggles one, their choice is what the group renders.
(def branch-expanded-path [:ui :thread-branch-expanded])
(def copied-thread-id-path [:ui :copied-thread-id])
(def create-form-path [:ui :thread-create])
(def archive-state-path [:ui :thread-archive])
(def delete-pending-path [:ui :thread-delete-pending])

(defn- input-value [value]
  (cond
    (keyword? value) (name value)
    (string? value) value
    (nil? value) ""
    :else (str value)))

(defn set-title-filter [state value]
  (assoc-in state title-filter-path (input-value value)))

(defn set-workdir-filter [state value]
  (assoc-in state workdir-filter-path (input-value value)))

(defn mark-copied [state thread-id & [reference?]]
  (-> state
      (assoc-in copied-thread-id-path (chat-model/normalize-thread-id thread-id))
      (assoc-in [:ui :copied-reference?] (boolean reference?))))

(defn clear-copied [state thread-id & [reference?]]
  (if (and (= (chat-model/normalize-thread-id thread-id)
              (get-in state copied-thread-id-path))
           (= (boolean reference?) (boolean (get-in state [:ui :copied-reference?]))))
    (mark-copied state nil)
    state))

(defn tag-ids
  "A normalized tag id vector: no blanks, no duplicates. This is the only shape
   the filter and the membership commands accept."
  [value]
  (->> (or value [])
       (map input-value)
       (remove str/blank?)
       distinct
       vec))

(defn thread-tag-ids [thread] (tag-ids (:tags thread)))

(defn tag-match?
  "Selected tags narrow the list: a Thread must carry every one of them."
  [selected thread]
  (let [selected (tag-ids selected)]
    (or (empty? selected)
        (let [present (set (thread-tag-ids thread))]
          (every? present selected)))))

(defn set-tag-filter [state selected]
  (assoc-in state tag-filter-path (tag-ids selected)))

(defn toggle-tag-filter [state tag-id]
  (let [tag-id (input-value tag-id)
        selected (tag-ids (get-in state tag-filter-path))]
    (assoc-in state tag-filter-path
              (if (some #{tag-id} selected)
                (vec (remove #{tag-id} selected))
                (conj selected tag-id)))))

(defn catalogue [state] (vec (or (get-in state tag-catalogue-path) [])))

(defn palette [state] (vec (or (get-in state tag-colors-path) [])))

(defn resolve-tags
  "Catalog entries for these ids, in the given order. An id the catalog no longer
   has (a tag deleted on another device) simply renders as nothing."
  [catalog ids]
  (let [by-id (into {} (map (fn [tag] [(:id tag) tag])) catalog)]
    (into [] (keep by-id) (tag-ids ids))))

(defn- title-match? [query thread]
  (or (str/blank? query)
      (str/includes? (str/lower-case (or (:title thread) "")) query)))

(defn- workdir-match? [workdir-id thread]
  (or (str/blank? workdir-id)
      (= workdir-id (input-value (chat-model/thread-workdir-id thread)))))

(defn filter-threads
  ([threads title-filter workdir-filter] (filter-threads threads title-filter workdir-filter []))
  ([threads title-filter workdir-filter tag-filter]
   (let [query (-> title-filter input-value str/lower-case str/trim)
         workdir-id (input-value workdir-filter)]
     (->> (or threads [])
          (filter #(and (title-match? query %)
                        (workdir-match? workdir-id %)
                        (tag-match? tag-filter %)))
          vec))))

(defn thread-forest
  "One list of Threads as a forest: each node is `{:thread t :children [...]}`
   in list order.

   A Thread whose parent is not in this list is a root, so a child in another
   folder — or filtered out by the current search — still shows, at the top,
   instead of vanishing. A parent cycle cannot arrive from the Server, but a node
   already on the current path is skipped rather than walked again."
  [threads]
  (let [threads (vec (or threads []))
        thread-ids (set (keep :id threads))
        children-by-parent
        (group-by :parent-thread-id
                  (filter #(and (:parent-thread-id %)
                                (contains? thread-ids (:parent-thread-id %)))
                          threads))
        roots (remove #(contains? thread-ids (:parent-thread-id %)) threads)]
    (letfn [(node [thread path]
              (let [path (conj path (:id thread))]
                {:thread thread
                 :children (into []
                                 (keep #(when-not (contains? path (:id %))
                                          (node % path)))
                                 (get children-by-parent (:id thread)))}))]
      (mapv #(node % #{}) roots))))

(defn thread-rows
  "Every Thread in one list, depth-first with its depth: the flat projection of
   `thread-forest` for the surfaces that look a row up rather than render it."
  [threads]
  (letfn [(rows [node depth]
            (cons {:thread (:thread node) :depth depth}
                  (mapcat #(rows % (inc depth)) (:children node))))]
    (vec (mapcat #(rows % 0) (thread-forest threads)))))

(defn- path-leaf [path]
  (let [path (some-> path str str/trim)
        trimmed (some-> path (str/replace #"[\\/]+$" ""))]
    (when-not (str/blank? path)
      (or (some-> trimmed (str/split #"[\\/]+") last not-empty)
          path))))

(defn- workdir-labels [workdirs workdir-id]
  (let [workdir (some #(when (= (:id %) workdir-id) %) workdirs)
        full-label (or (:path workdir) (:name workdir) workdir-id)]
    {:label (or (path-leaf (:path workdir))
                (:name workdir)
                (path-leaf workdir-id))
     :full-label full-label}))

(defn- find-entity
  "The entity this id names, or nil. Ids are compared as text: a row may carry
   the same id as a number, a keyword or a string."
  [entities entity-id]
  (some #(when (= (input-value (or (:id %) (:value %)))
                  (input-value entity-id)) %)
        entities))

(defn- entity-label
  [entities entity-id]
  (let [entity (find-entity entities entity-id)]
    (or (:display-name entity)
        (:label entity)
        (:name entity)
        (some-> entity-id input-value not-empty))))

(defn thread-preview
  "Hover metadata for one thread row. The model is the selection frozen on the
   session row at creation, so it never depends on the mutable model catalogue."
  [state thread]
  (let [workdir-id (chat-model/thread-workdir-id thread)
        bot-name (get (:directory-bot-names state) (:bot-id thread))
        agent-id (:agent-id thread)
        runner-id (or (:runner-id thread) (get-in thread [:metadata :runner-id]))
        ;; The catalogue only knows this client's own runners, so a Thread that
        ;; ran elsewhere has no workdir row to match. Its path still says where
        ;; it is; the derived id (`["runner" "/path"]`) says nothing to a reader.
        workdir (find-entity (:workdirs state) workdir-id)]
    (cond-> {:created-at (:created-at thread)
     :updated-at (:updated-at thread)
     :model (or (:model-label thread) (:model-id thread))
     :agent (if (str/starts-with? (str agent-id) "bot:")
              (or bot-name "Bot")
              (session-model/agent-display-name
               agent-id (or ({"learn-teach" "Learn" "router" "Router"} agent-id)
                            (entity-label (get-in state [:ui :agents :directory :agents]) agent-id))))
     :runner (entity-label (:runners state) runner-id)
     :folder (or (:name workdir)
                 (:path workdir)
                 (:workdir thread)
                 (:workdir-path thread)
                 workdir-id)}
      bot-name (assoc :bot bot-name))))

(def attention-path
  "Host-owned read position for the Thread list: `{:seen-at {thread-id
   canonical-activity}}` — the newest Server activity stamp this client has read
   per Thread. Stamps are Server activity values, so a reader never compares a
   client clock against them. A host that never writes this path gets no unread
   indicator at all."
  [:ui :thread-attention])

(def hidden-path
  "Host-owned page visibility. A hidden page is not reading anything."
  [:ui :page-hidden?])

(defn reading-thread-id
  "The Thread this client is reading right now: the open Thread, unless the page
   is hidden, in which case the person cannot be looking at it."
  [state]
  (let [thread-id (some-> (chat-model/current-active-thread-id state) str)]
    (when (and (not (get-in state hidden-path))
               (not (str/blank? thread-id)))
      thread-id)))

(defn raw-thread-status
  "The Server's summary status as one keyword, `:waiting_user` normalized."
  [thread]
  (if (:waiting-for-answer? thread)
    :waiting-user
    (some-> (:status thread) name (str/replace "_" "-") keyword)))

(defn thread-status
  "The Thread state a person reads in the row's hover card. A paused Round — a
   failed model Round awaiting a retry — is a Thread that stopped without
   finishing, so it reads as `:failed` instead of looking idle.

   The Server's own `:running` is a working Thread whether or not the caller also
   knows the Thread is in flight, so this totalizes over that vocabulary instead
   of falling through to `:idle`: a surface that passes no hint still cannot
   report a working Thread as idle."
  [thread running?]
  (let [status (raw-thread-status thread)]
    (cond
      (contains? #{:active :running} status) :active
      (contains? #{:waiting-user :failed :idle} status) status
      (= :paused status) :failed
      running? :active
      :else :idle)))

(defn thread-attention
  "The one indicator a Thread carries, derived from facts only:

   - `:waiting-user` — an unanswered question takes priority over a live Turn,
   - `:running` — a Turn is in flight; the only animated state,
   - `:unread-completed` — settled activity this client has not read yet,
   - `:unread-failed` — the same, for a Thread that stopped without finishing,
   - nil — nothing to show.

   Activity is compared against `attention-state` (`attention-path`). A Thread
   with no marker is never unread: this client cannot say what it has missed.
   `reading-id` is never unread either, so activity landing in the open Thread
   cannot flash an indicator there."
  [thread running? attention-state reading-id]
  (let [status (raw-thread-status thread)
        id (:id thread)
        activity-at (:updated-at thread)
        seen-at (get (:seen-at attention-state) id)]
    (cond
      (= :waiting-user status) :waiting-user
      (or running? (contains? #{:active :running} status)) :running
      (= id reading-id) nil
      (nil? activity-at) nil
      (nil? seen-at) nil
      (<= activity-at seen-at) nil
      (contains? #{:failed :paused} status) :unread-failed
      :else :unread-completed)))

(defn peek-snapshot
  "One Thread as a peek card renders it, for a surface that shows a Thread
   reference instead of a row (a conversation's sender chip).

   The list's rows and a chip read a Thread the same way: same frozen selection,
   same status rule, same tags. A chip has no tag editor, so the card is a
   tooltip there rather than a dialog.

   `:attention` is the row's own indicator, so a chip can paint the dot the list
   would paint for the same Thread instead of inventing a second status rule."
  [state thread]
  (let [running? (contains? (chat-model/effective-running-thread-ids state) (:id thread))]
    {:thread-id (:id thread)
     :title (:title thread)
     :state (name (thread-status thread running?))
     :attention (thread-attention thread running?
                                  (get-in state attention-path)
                                  (reading-thread-id state))
     :metadata (thread-preview state thread)
     :tags (:tags thread)}))

(defn- thread-group-key [thread]
  (let [workdir-id (input-value (chat-model/thread-workdir-id thread))]
    (if (str/blank? workdir-id)
      "thread-group:no-workdir"
      (str "thread-group:workdir:" workdir-id))))

(defn- group-expanded? [state group-key]
  (let [saved (get-in state group-expanded-path {})]
    (if (contains? saved group-key)
      (true? (get saved group-key))
      (= group-key
         (some-> (chat-model/resolved-active-thread state)
                 thread-group-key)))))

(defn toggle-group-expanded [state group-key]
  (assoc-in state (conj group-expanded-path group-key)
            (not (group-expanded? state group-key))))

(defn set-branch-expanded
  "Record which Threads a person has open in one folder group.

   The tree reports the whole open list after a toggle, so this stores a set
   rather than flipping one id: what the element says it shows is what the next
   render renders. From then on the group keeps the person's choice instead of
   the default the open Thread would imply."
  [state group-key expanded-ids]
  (assoc-in state (conj branch-expanded-path group-key)
            (into #{} (keep #(some-> % str str/trim not-empty)) expanded-ids)))

(defn rows-in-order
  "Every annotated row of a rendered branch forest, parents before their
   children, for the surfaces that search rows instead of drawing them."
  [rows]
  (mapcat (fn [row]
            (cons row (rows-in-order (:children row))))
          (or rows [])))

(defn- grouped-threads [threads]
  (->> threads
       (reduce (fn [{:keys [order groups] :as acc} thread]
                 (let [group-key (thread-group-key thread)]
                   (cond-> (assoc acc :groups (update groups group-key (fnil conj []) thread))
                     (not (contains? groups group-key)) (assoc :order (conj order group-key)))))
               {:order [] :groups {}})
       ((fn [{:keys [order groups]}]
          (mapv (fn [group-key] [group-key (get groups group-key)]) order)))))

(defn select-intent [thread-id]
  {:source :thread-selector :action select-action :op "threads/select"
   :path-params {:id (chat-model/normalize-thread-id thread-id)}})
(defn create-intent
  ([] (create-intent nil))
  ([input]
   {:source :thread-selector :action create-action :op "threads/new" :input (or input {})}))

(defn- available-value [candidates values]
  (let [values (set (map input-value values))]
    (some #(when (contains? values (input-value %)) (input-value %)) candidates)))

(defn open-create [state input]
  (if (get-in state (conj create-form-path :pending?))
    state
    (let [active (chat-model/resolved-active-thread state)
          models (:model-options state)
          workdirs (:workdirs state)
          ;; Prefill uses the same command-input keys the create intent emits.
          prefilled (fn [key] (or (get input (name key)) (get input key)))]
      (assoc-in state create-form-path
                {:open? true :input (or input {})
                 :model-id (available-value
                            [(prefilled :model_id)
                             (:model-id active)
                             (:value (some #(when (:default? %) %) models))
                             (:value (first models))]
                            (map :value models))
                 :workdir-id (available-value
                              [(prefilled :workdir_id)
                               (chat-model/thread-workdir-id active)
                               (get-in state workdir-filter-path)
                               (:id (first workdirs))]
                              (map :id workdirs))}))))

(defn close-create [state]
  (if (get-in state (conj create-form-path :pending?))
    state
    (update-in state [:ui] dissoc :thread-create)))

(defn set-create-field [state field value]
  (if (get-in state (conj create-form-path :pending?))
    state
    (assoc-in state (conj create-form-path field) (input-value value))))

(defn create-form [state]
  (let [{:keys [model-id workdir-id pending?] :as form} (get-in state create-form-path)]
    (assoc form :can-submit?
           (boolean (and (:open? form) (not pending?)
                         (available-value [model-id] (map :value (:model-options state)))
                         (available-value [workdir-id] (map :id (:workdirs state))))))))

(defn create-form-intent [state]
  (let [{:keys [input model-id workdir-id can-submit?]} (create-form state)]
    (when can-submit?
      (create-intent (-> (dissoc input "model_id" :model_id "workdir_id" :workdir_id)
                         (assoc "model_id" model-id "workdir_id" workdir-id))))))

(defn finish-create [state error]
  (if error
    (update-in state create-form-path assoc :pending? false :error error)
    (update-in state [:ui] dissoc :thread-create)))

(defn delete-intent [thread-id]
  (let [thread-id (chat-model/normalize-thread-id thread-id)]
    {:source :thread-selector :action delete-action :op "threads/delete"
     :thread-id thread-id :path-params {:id thread-id}}))

(defn request-delete [state thread-id]
  (let [thread-id (chat-model/normalize-thread-id thread-id)
        thread (or (some #(when (= thread-id (chat-model/normalize-thread-id (:id %))) %)
                         (:threads state))
                   (get-in (session-model/data state session-model/index-key) [:sessions thread-id]))]
    (assoc-in state delete-pending-path
              {:thread-id thread-id
               :title (:title thread)})))

(defn clear-delete-pending [state]
  (assoc-in state delete-pending-path nil))

(defn delete-pending [state]
  (when-let [pending (get-in state delete-pending-path)]
    (assoc pending :busy? (= :pending (get-in state (conj (command-model/status-path
                                                          (delete-intent (:thread-id pending))) :state))))))

(defn- failure-message [error]
  (or (:message error)
      (get-in error [:response-body :error])
      "Unable to archive thread."))

(defn archive-intent [state thread-id & [total]]
  (host-intent/archive-thread state
                              {:source :thread-selector
                               :action archive-action
                               :total total
                               :thread-id (chat-model/normalize-thread-id thread-id)}))

(defn unarchive-intent [state thread-id]
  (host-intent/unarchive-thread state
                                {:source :thread-selector
                                 :action archive-action
                                 :thread-id (chat-model/normalize-thread-id thread-id)}))

(defn mark-archive-requested [state thread-id]
  (assoc-in state archive-state-path
            {:thread-id (chat-model/normalize-thread-id thread-id)
             :pending? true
             :error nil}))

(defn mark-archive-failed [state thread-id error]
  (assoc-in state archive-state-path
            {:thread-id (chat-model/normalize-thread-id thread-id)
             :pending? false
             :error (failure-message error)}))

(defn clear-archive-state [state]
  (assoc-in state archive-state-path nil))

;; ---------------------------------------------------------------------------
;; Tags. The vocabulary is the account's, so this module only names intents and
;; keeps the editor's local state; the Server owns ownership, limits and colors.

(def default-tag-editor
  {:open? false :thread-id nil
   :draft "" :color nil
   :renaming nil :confirming-delete nil
   :pending? nil :error nil})

(defn- tag-editor [state] (merge default-tag-editor (get-in state tag-editor-path)))

(defn- thread-by-id [state thread-id]
  (some #(when (= thread-id (:id %)) %) (:threads state)))

(defn open-tag-editor
  "Open the editor on one Thread. Re-opening the same Thread keeps a half-typed
   name rather than dropping the user's input."
  [state thread-id]
  (let [thread-id (chat-model/normalize-thread-id thread-id)
        current (get-in state tag-editor-path)]
    (assoc-in state tag-editor-path
              (assoc (if (= thread-id (:thread-id current))
                       (tag-editor state)
                       default-tag-editor)
                     :open? true :thread-id thread-id :error nil))))

(defn close-tag-editor [state]
  (assoc-in state tag-editor-path default-tag-editor))

(defn set-tag-draft [state value]
  (-> state
      (assoc-in (conj tag-editor-path :draft) (input-value value))
      (assoc-in (conj tag-editor-path :error) nil)))

(defn set-tag-color [state color]
  (assoc-in state (conj tag-editor-path :color) (when-not (str/blank? (input-value color))
                                                  (input-value color))))

(defn begin-tag-rename [state tag-id]
  (let [tag (some #(when (= tag-id (:id %)) %) (catalogue state))]
    (-> state
        (assoc-in (conj tag-editor-path :renaming)
                  {:tag-id tag-id :draft (input-value (:name tag))})
        (assoc-in (conj tag-editor-path :confirming-delete) nil)
        (assoc-in (conj tag-editor-path :error) nil))))

(defn cancel-tag-rename [state]
  (-> state
      (assoc-in (conj tag-editor-path :renaming) nil)
      (assoc-in (conj tag-editor-path :error) nil)))

(defn set-tag-rename-draft [state value]
  (-> state
      (update-in (conj tag-editor-path :renaming) assoc :draft (input-value value))
      (assoc-in (conj tag-editor-path :error) nil)))

(defn request-tag-delete [state tag-id]
  (-> state
      (assoc-in (conj tag-editor-path :confirming-delete) tag-id)
      (assoc-in (conj tag-editor-path :renaming) nil)
      (assoc-in (conj tag-editor-path :error) nil)))

(defn cancel-tag-delete [state]
  (assoc-in state (conj tag-editor-path :confirming-delete) nil))

(defn mark-tag-pending [state pending?]
  (-> state
      (assoc-in (conj tag-editor-path :pending?) (when pending? pending?))
      (assoc-in (conj tag-editor-path :error) nil)))

(defn mark-tag-failed [state error]
  (-> state
      (assoc-in (conj tag-editor-path :pending?) nil)
      (assoc-in (conj tag-editor-path :error)
                (or (:message error) (get-in error [:response-body :error]) "Tag update failed."))))

(defn clear-tag-pending
  "A membership write finished: keep the draft, only the pending state clears."
  [state]
  (-> state
      (assoc-in (conj tag-editor-path :pending?) nil)
      (assoc-in (conj tag-editor-path :error) nil)))

(defn mark-tag-done [state]
  (-> state
      (assoc-in (conj tag-editor-path :pending?) nil)
      (assoc-in (conj tag-editor-path :error) nil)
      (assoc-in (conj tag-editor-path :draft) "")
      (assoc-in (conj tag-editor-path :color) nil)
      (assoc-in (conj tag-editor-path :renaming) nil)
      (assoc-in (conj tag-editor-path :confirming-delete) nil)))

(defn- ordered-catalogue [tags]
  (->> tags
       (sort-by (fn [{:keys [name]}] [(str/lower-case (input-value name)) (input-value name)]))
       vec))

(defn set-catalogue
  "The local vocabulary read model. Thread chips themselves arrive through the
   session index; only the catalog is client-held."
  [state tags]
  (assoc-in state tag-catalogue-path (ordered-catalogue (or tags []))))

(defn add-catalogue-tag [state tag]
  (if (str/blank? (input-value (:id tag)))
    state
    (set-catalogue state (conj (into [] (remove #(= (:id %) (:id tag))) (catalogue state)) tag))))

(defn replace-catalogue-tag [state tag]
  (add-catalogue-tag state tag))

(defn remove-catalogue-tag [state tag-id]
  (set-catalogue state (remove #(= (:id %) tag-id) (catalogue state))))

(defn create-tag-intent [state]
  (let [{:keys [draft color]} (tag-editor state)]
    (when-not (str/blank? (input-value draft))
      (host-intent/create-tag state {:source :thread-selector
                                     :action create-tag-action
                                     :name (input-value draft)
                                     :color color}))))

(defn rename-tag-intent [state]
  (let [{:keys [draft tag-id]} (:renaming (tag-editor state))]
    (when-not (str/blank? (input-value draft))
      (host-intent/update-tag state {:source :thread-selector
                                     :action rename-tag-action
                                     :tag-id tag-id
                                     :name (input-value draft)}))))

(defn delete-tag-intent [state tag-id]
  (host-intent/delete-tag state {:source :thread-selector
                                 :action delete-tag-action
                                 :tag-id tag-id}))

(defn toggle-thread-tag-intent
  "Adding or removing one chip is one replacement of the Thread's tag set, so a
   list edit never depends on a per-tag endpoint."
  [state thread tag-id]
  (let [thread-id (chat-model/normalize-thread-id (:id thread))
        current (thread-tag-ids thread)
        tag-id (input-value tag-id)]
    (host-intent/set-thread-tags state
                                 {:source :thread-selector
                                  :action toggle-thread-tag-action
                                  :thread-id thread-id
                                  :tag-ids (if (some #{tag-id} current)
                                             (vec (remove #{tag-id} current))
                                             (conj current tag-id))})))

(defn thread-tag-intent
  "Membership intent for one Thread id, from whichever module state the caller
   holds. Views read the session projection, where `:threads` is derived from the
   session index; an event holds the raw database, whose `:threads` is the empty
   seed the app ships with, not a rendered list. Projecting whenever that list is
   empty keeps a Thread the row visibly shows from being invisible to its own
   tag command."
  [state thread-id tag-id]
  (let [state (if (seq (:threads state))
                state
                (session-model/presentation-state state))]
    (when-let [thread (some (fn [candidate]
                              (when (= (str thread-id) (str (:id candidate)))
                                candidate))
                            (:threads state))]
      (toggle-thread-tag-intent state thread tag-id))))

(defn get-editor-open? [state]
  (let [{:keys [open? thread-id]} (tag-editor state)]
    (boolean (and open? thread-id))))

(def max-tags-per-thread
  "Matches the Server's per-Thread cap; the note under the editor only helps
   once the user is close enough to it to need the number."
  20)

(def tag-limit-note-threshold 15)

(defn- tag-editor-view [state catalog]
  (let [{:keys [thread-id] :as editor} (tag-editor state)
        thread (when thread-id (thread-by-id state thread-id))
        current (thread-tag-ids thread)]
    (assoc editor
           :open? (boolean (:open? editor))
           :thread-title (:title thread)
           :current-tags (resolve-tags catalog current)
           :near-limit? (>= (count current) tag-limit-note-threshold)
           :at-limit? (>= (count current) max-tags-per-thread)
           :available-tags (into [] (remove (fn [tag] (some #{(:id tag)} current))) catalog))))

(defn attention-by-id [state]
  (let [running (chat-model/effective-running-thread-ids state)
        attention (get-in state attention-path)
        reading (reading-thread-id state)]
    (into {} (keep (fn [{:keys [id] :as thread}]
                     (when-let [status (thread-attention thread (contains? running id) attention reading)]
                       [id status])))
          (:threads state))))

(defn render-model [state]
  (let [all-threads (vec (or (:threads state) []))
        sessions (:sessions (session-model/data state session-model/index-key))
        archive-tree (when (host/capability? state :archive-thread)
                       (session-state/archive-tree
                        (if sessions
                          (vals sessions)
                          (map #(assoc % :parent-session-id (:parent-thread-id %)) all-threads))))
        workdirs (vec (or (:workdirs state) []))
        active-thread-id (chat-model/current-active-thread-id state)
        running-thread-ids (chat-model/effective-running-thread-ids state)
        indicators (attention-by-id state)
        copied-thread-id (get-in state copied-thread-id-path)
        copied-reference? (get-in state [:ui :copied-reference?])
        generate (:generate (title-model/module-state state))
        title-filter (input-value (get-in state title-filter-path))
        workdir-filter (input-value (get-in state workdir-filter-path))
        tag-filter (tag-ids (get-in state tag-filter-path))
        catalog (catalogue state)
        bot-work (group-by :bot-id (filter #(contains? (:directory-bot-names state) (:bot-id %)) all-threads))
        searching? (or (not (str/blank? title-filter)) (not (str/blank? workdir-filter)) (seq tag-filter))
        listed (if (or searching? (empty? bot-work)) all-threads
                   (filterv #(not (contains? bot-work (:bot-id %))) all-threads))
        threads (filter-threads listed title-filter workdir-filter tag-filter)
        attention-for (comp indicators :id)
        group-attention
        (reduce (fn [groups thread]
                  (let [attention (attention-for thread)]
                    (if attention
                      (update groups (thread-group-key thread) (fnil conj #{}) attention)
                      groups)))
                {} listed)
        annotate-row
        (fn [{:keys [thread depth]}]
          (let [thread-id (:id thread)
                running? (contains? running-thread-ids thread-id)]
            {:thread thread
             :archive-total (get-in archive-tree [thread-id :total] 1)
             :thread-preview (thread-preview state thread)
             :tags (resolve-tags catalog (thread-tag-ids thread))
             :depth depth
             :active? (= thread-id active-thread-id)
             :generating? (title-model/generating-thread? state thread-id)
             :generate-error (when (= thread-id (:thread-id generate)) (:error generate))
             :running? running?
             :status (thread-status thread running?)
             :attention (attention-for thread)
             :reference-text (some-> (reference/token thread) :value reference/text)
             :reference-copied? (and (= thread-id copied-thread-id) copied-reference?)
             :copied? (and (= thread-id copied-thread-id) (not copied-reference?))
             :archive-error (when (= thread-id
                                     (:thread-id (get-in state archive-state-path)))
                              (:error (get-in state archive-state-path)))}))
        annotate-tree
        (fn annotate-tree [node depth expanded-ids]
          (let [children (mapv #(annotate-tree % (inc depth) expanded-ids)
                               (:children node))
                row (annotate-row (select-keys node [:thread]))
                own (:attention row)]
            (assoc row
                   :depth depth
                   :children children
                   :has-children? (boolean (seq children))
                   :child-count (count children)
                   :expanded? (contains? expanded-ids (:id (:thread node)))
                   :subtree-attention (into (if own #{own} #{}) (mapcat :subtree-attention) children))))
        ;; What the open Thread implies: the branch that holds it starts open,
        ;; so a list never hides the row a person is reading.
        default-expanded-ids
        (fn [nodes]
          (let [holds-active?
                (fn holds-active? [node]
                  (or (= active-thread-id (:id (:thread node)))
                      (boolean (some holds-active? (:children node)))))]
            (into #{} (keep (fn [node]
                              (when (and (seq (:children node)) (holds-active? node))
                                (:id (:thread node)))))
                  nodes)))
        thread-groups
        (mapv (fn [[group-key group-threads]]
                (let [workdir-id (some-> group-threads first chat-model/thread-workdir-id input-value)
                      workdir-id (when-not (str/blank? workdir-id) workdir-id)
                      {:keys [label full-label]} (if (and (nil? workdir-id) (session-model/enabled? state))
                                                  {:label "Server" :full-label "Server"}
                                                  (workdir-labels workdirs workdir-id))
                      forest (thread-forest group-threads)
                      forced-expanded? (not (str/blank? title-filter))
                      expanded-ids (or (get-in state (conj branch-expanded-path group-key))
                                       (default-expanded-ids forest))
                      expanded-ids (if forced-expanded?
                                     (into expanded-ids
                                           (keep #(when (seq (:children %)) (:id (:thread %))))
                                           forest)
                                     expanded-ids)
                      rows (mapv #(annotate-tree % 0 expanded-ids) forest)
                      active? (boolean (some (comp :active?) (rows-in-order rows)))]
                  {:key group-key
                   :workdir-id workdir-id
                   :label label
                   :full-label full-label
                   :attention (get group-attention group-key #{})
                   :rows rows
                   :expanded-ids expanded-ids
                   :active? active?
                   :forced-expanded? forced-expanded?
                   :expanded? (or forced-expanded? (group-expanded? state group-key))}))
              (grouped-threads threads))]
    {:active-thread-id active-thread-id
     :attention-by-id indicators
     :private-rows (into {} (for [[bot id] (:directory-private state)
                                  :let [session (get sessions id)] :when session]
                              [bot {:status (thread-status session (contains? running-thread-ids id))
                                    :copied? (= id copied-thread-id)
                                    :thread-preview (thread-preview state (assoc session :updated-at (:activity-at session)))}]))
     :bot-work (into {} (for [[id work] bot-work
                              :let [key (str "bot:" id)
                                    forest (thread-forest work)
                                    expanded (or (get-in state (conj branch-expanded-path key))
                                                 (into #{} (keep :parent-thread-id) work))]]
                          [id {:key key :expanded-ids expanded
                               :rows (mapv #(annotate-tree % 0 expanded) forest)
                               :counts (frequencies (keep attention-for work))}]))
     :all-threads all-threads
     :threads threads
     :thread-rows (mapv annotate-row (thread-rows threads))
     :thread-groups thread-groups
     :workdirs workdirs
     :generate-title-supported? (host/capability? state :generate-thread-title)
     :title-generation-pending? (= :pending (:status generate))
     :deleting? (boolean (:busy? (delete-pending state)))
     :archive-supported? (host/capability? state :archive-thread)
     :archiving? (boolean (:pending? (get-in state archive-state-path)))
     :model-options (vec (or (:model-options state) []))
     :create-form (create-form state)
     :delete-pending (delete-pending state)
     :title-filter title-filter
     :workdir-filter workdir-filter
     :tags-supported? (host/capability? state :thread-tags)
     :tag-catalogue catalog
     :tag-colors (palette state)
     :tag-filter tag-filter
     :tag-filter-tags (resolve-tags catalog tag-filter)
     :tag-editor (tag-editor-view state catalog)
     :shown-count (count threads)
     :total-count (count listed)}))
