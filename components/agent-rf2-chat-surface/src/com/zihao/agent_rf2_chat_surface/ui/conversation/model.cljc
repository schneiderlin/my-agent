(ns com.zihao.agent-rf2-chat-surface.ui.conversation.model
  (:require
   [clojure.string :as str]
   [com.zihao.agent-rf2-chat-surface.command-model :as command-model]
   [com.zihao.agent-rf2-chat-surface.ui.conversation.item :as conversation-item]
   [com.zihao.agent-rf2-chat-surface.model :as chat-model]
   [com.zihao.agent-rf2-chat-surface.preferences :as preferences]
   [com.zihao.agent-rf2-chat-surface.host.intent :as host-intent]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.agent-rf2-chat-surface.ui.conversation.paths :as paths]
   [com.zihao.agent-rf2-chat-surface.ui.thread-selector.model :as thread-selector]
   [com.zihao.agent-rf2-chat-surface.ui.tool-result.routes :as tool-routes]
   [com.zihao.agent-session-state.interface :as session-state]))

(def retry-action "conversation/retry")
(def regenerate-action "conversation/regenerate")
(def truncate-action "conversation/truncate")
(def fork-action "conversation/fork")
(def copy-step-reference-action "conversation/copy-step-reference")
(def toggle-tool-section-action "conversation/toggle-tool-section")
(def enhance-diff-action "conversation/enhance-diff")
(def expand-diff-gap-action "conversation/expand-diff-gap")
(def toggle-all-diff-context-action "conversation/toggle-all-diff-context")

;; These ids live beside the pure renderer so CLJ and CLJS emit the same action
;; contract. The CLJS event interpreter registers handlers for these exact ids.
(def retry-requested-id
  :com.zihao.agent-rf2-chat-surface.ui.conversation.event/retry-requested)
(def regenerate-requested-id
  :com.zihao.agent-rf2-chat-surface.ui.conversation.event/regenerate-requested)
(def truncate-requested-id
  :com.zihao.agent-rf2-chat-surface.ui.conversation.event/truncate-requested)
(def truncate-cancelled-id
  :com.zihao.agent-rf2-chat-surface.ui.conversation.event/truncate-cancelled)
(def truncate-confirmed-id
  :com.zihao.agent-rf2-chat-surface.ui.conversation.event/truncate-confirmed)
(def fork-requested-id
  :com.zihao.agent-rf2-chat-surface.ui.conversation.event/fork-requested)
(def copy-step-reference-requested-id
  :com.zihao.agent-rf2-chat-surface.ui.conversation.event/copy-step-reference-requested)
(def toggle-tool-section-requested-id
  :com.zihao.agent-rf2-chat-surface.ui.conversation.event/toggle-tool-section-requested)
(def expand-diff-gap-requested-id
  :com.zihao.agent-rf2-chat-surface.ui.conversation.event/expand-diff-gap-requested)
(def toggle-all-diff-context-requested-id
  :com.zihao.agent-rf2-chat-surface.ui.conversation.event/toggle-all-diff-context-requested)

(defn- normalize-id
  [value]
  (cond
    (keyword? value) (name value)
    (string? value) value
    (nil? value) nil
    :else (str value)))

(defn- blank->nil
  [value]
  (let [value* (some-> value normalize-id str/trim)]
    (when-not (str/blank? value*)
      value*)))

(defn active-thread-id
  [state]
  (chat-model/current-active-thread-id state))

(defn copied-step-reference
  [state]
  (or (get-in state paths/copied-step-reference-path)
      (:copied-step-reference state)))

(defn collapsed-tool-sections
  [state]
  (set (or (get-in state paths/collapsed-tool-sections-path)
           (:collapsed-tool-sections state)
           #{})))

(defn diff-enhancements
  [state]
  (or (get-in state paths/diff-enhancements-path) {}))

(defn diff-context
  [state]
  (or (get-in state paths/diff-context-path) {}))

(defn- item-file-path
  [item]
  (or (get-in item [:arg :filePath])
      (get-in item [:arg :file_path])
      (get-in item [:arg :file-path])
      (get-in item [:arg :path])
      (get-in item [:arg "filePath"])
      (get-in item [:arg "file_path"])
      (get-in item [:arg "file-path"])
      (get-in item [:arg "path"])))

(defn diff-request-key
  [thread-id item]
  (when-let [item-id (conversation-item/item-id item)]
    (let [{:keys [old new]} (:ui-diff item)]
      (when (and (string? old) (string? new))
        (str thread-id "::" item-id "::" (hash [old new (item-file-path item)]))))))

(defn diff-enhancement
  [thread-id enhancements item]
  (some-> (diff-request-key thread-id item)
          enhancements))

(defn diff-context-for
  [contexts request-key]
  (or (get contexts request-key) {}))

(defn- enum-keyword
  [value]
  (cond
    (keyword? value) value
    (string? value) (keyword value)
    :else nil))

(defn- content-lines
  [content]
  (if (str/blank? content)
    []
    (vec (str/split-lines content))))

(defn- context-line-row
  [old-lines new-lines left-line-number right-line-number]
  {:kind :line
   :changed? false
   :expanded-context? true
   :left-line-number left-line-number
   :right-line-number right-line-number
   :left (cond-> []
           left-line-number
           (conj {:text (str left-line-number " ") :role :line-number}
                 {:text (get old-lines (dec left-line-number) "")}))
   :right (cond-> []
            right-line-number
            (conj {:text (str right-line-number " ") :role :line-number}
                  {:text (get new-lines (dec right-line-number) "")}))})

(defn- gap-context-rows
  [gap ui-diff expansion all?]
  (let [old-lines (content-lines (:old ui-diff))
        new-lines (content-lines (:new ui-diff))
        left-count (or (:left-count gap) 0)
        right-count (or (:right-count gap) 0)
        row-count (max left-count right-count)
        show-all? (or all? (:all? expansion))
        head-count (if show-all?
                     row-count
                     (min row-count (or (:head expansion) 0)))
        tail-count (if show-all?
                     0
                     (min (- row-count head-count) (or (:tail expansion) 0)))
        hidden-count (- row-count head-count tail-count)
        row-at (fn [offset]
                 (context-line-row
                  old-lines
                  new-lines
                  (when (< offset left-count) (+ (:left-start gap) offset))
                  (when (< offset right-count) (+ (:right-start gap) offset))))
        head-rows (mapv row-at (range head-count))
        tail-start (- row-count tail-count)
        tail-rows (mapv row-at (range tail-start row-count))
        remaining-gap (when (pos? hidden-count)
                        (-> gap
                            (assoc :left-start (+ (:left-start gap) head-count)
                                   :right-start (+ (:right-start gap) head-count)
                                   :left-count hidden-count
                                   :right-count hidden-count
                                   :hidden-count hidden-count)))]
    (cond-> head-rows
      remaining-gap (conj remaining-gap)
      (seq tail-rows) (into tail-rows))))

(defn expanded-review-rows
  "Materialize only the unchanged ranges the operator chose to reveal."
  [review-diff ui-diff context]
  (let [all? (true? (:all? context))
        gap-expansions (or (:gaps context) {})]
    (->> (:rows review-diff)
         (mapcat (fn [{:keys [kind id] :as row}]
                   (if (= :gap (enum-keyword kind))
                     (gap-context-rows row ui-diff (get gap-expansions id) all?)
                     [row])))
         vec)))

(defn step-reference
  [active-thread-id step-id]
  (cond
    (and (some? active-thread-id)
         (not (str/blank? (str active-thread-id)))
         (some? step-id)
         (not (str/blank? (str step-id))))
    (str active-thread-id ":" step-id)

    :else
    step-id))

(defn retryable-assistant-error?
  [item]
  (if (contains? item :retryable)
    (true? (:retryable item))
    (let [error* (:error item)]
      (or (true? error*)
          (string? error*)
          (and (map? error*)
               (not= false (:retryable? error*)))))))

(defn derived-assistant-error-text
  [item]
  (let [content (some-> (:content item) str str/trim)
        error* (:error item)]
    (cond
      (not (str/blank? content)) nil
      (string? error*) error*
      (map? error*) (:message error*)
      :else nil)))

(defn tool-section-key
  [item section]
  (tool-routes/section-key item section))

(defn tool-section-expanded?
  [collapsed-sections item section default-expanded?]
  (let [present? (contains? (set (or collapsed-sections #{}))
                            (tool-section-key item section))]
    (if default-expanded?
      (not present?)
      present?)))

(defn thread-peeks
  "Every Thread this conversation can name, by handle, as the chip and its peek
   card read it.

   The snapshot comes from the same projection the Thread list renders, never
   from the raw store: `:running-thread-ids`, the runner catalogue and the workdir
   rows are derived there, and a chip that read the raw store would call a
   working Thread idle and print a runner's id where the list prints its name."
  [state]
  (let [state (session/presentation-state state)]
    (into {}
          (keep (fn [thread]
                  (when-let [handle (:handle thread)]
                    [handle (thread-selector/peek-snapshot state thread)])))
          (:threads state))))

(defn thread-chip
  "The chip one Thread reference paints, with this conversation's peek card.

   Both directions call it — the sender chip on an inbound message and the tool
   row that spawned or mailed a Thread — so one Thread cannot be named one way on
   the way in and another way on the way out. `thread-reference/chip` owns the
   rule (a handle a press can open, the live title when there is one); this only
   supplies the card the conversation already holds.

   Parameters:
   - `peeks` — `thread-peeks` of the conversation being painted
   - `ref` — a thread reference

   Returns: `{:thread handle :title title}`, or nil when the reference has no
   handle to open."
  [peeks ref]
  (session-state/thread-chip ref (get peeks (:thread ref))))

(defn build-render-model
  [state]
  (let [ui (:ui state)
        thread-id (active-thread-id state)]
    {:items (chat-model/active-conversation-items state thread-id)
     :active-thread-id thread-id
     ;; The inline annotation editor is a text-submit surface too, so it reads
     ;; the same account send gesture as the composer.
     :submit-shortcut (preferences/submit-shortcut state)
     :copied-step-reference (copied-step-reference state)
     ;; `:ui` is the host's presentation root, not a legacy fallback: the app
     ;; seeds and updates loading/error there.
     :loading? (boolean (or (:loading? state)
                            (:loading? ui)))
     :error (or (:error state)
                (:error ui))
     :collapsed-tool-sections (collapsed-tool-sections state)
     :diff-enhancements (diff-enhancements state)
     :diff-context (diff-context state)
     :truncate-supported? (boolean
                           (host-intent/truncate state
                                                 {:thread-id thread-id
                                                  :step-id "capability-probe"}))
     :truncate-disabled? (contains? (chat-model/effective-running-thread-ids state)
                                    thread-id)
     :truncate-pending (get-in state paths/truncate-pending-path)
     :truncate-busy? (= :pending
                        (get-in state (conj (command-model/status-path
                                             {:action truncate-action :thread-id thread-id}) :state)))
     :last-intent (get-in state paths/last-intent-path)}))

(defn- record-intent
  [state intent]
  (assoc-in state paths/last-intent-path
            (assoc intent
                   :source :conversation
                   :thread-id (or (:thread-id intent)
                                  (active-thread-id state)))))

(defn record-command-intent
  [state intent]
  (if intent
    (record-intent state intent)
    state))

(defn conversation-turn-index-from-step-id
  [items step-id]
  (when-let [step-id (blank->nil step-id)]
    (loop [remaining (vec (or items []))
           idx 0]
      (if-let [item (first remaining)]
        (let [item-type (:type item)
              match? (and (= :user item-type)
                          (= step-id (:step-id item)))]
          (if match?
            idx
            (recur (subvec remaining 1)
                   (if (#{:user :assistant :runtime} item-type)
                     (inc idx)
                     idx))))
        nil))))

(defn retry-command-intent
  [state step-id]
  (when-let [thread-id (blank->nil (active-thread-id state))]
    (let [step-id (blank->nil step-id)]
      (host-intent/retry state
                         {:source :conversation
                          :action retry-action
                          :thread-id thread-id
                          :step-id step-id}))))

(defn regenerate-command-intent
  [state step-id]
  (when-let [thread-id (blank->nil (active-thread-id state))]
    (when-let [step-id (blank->nil step-id)]
      (host-intent/regenerate state
                              {:source :conversation
                               :action regenerate-action
                               :thread-id thread-id
                               :step-id step-id}))))

(defn truncate-command-intent
  [state step-id]
  (when-let [thread-id (blank->nil (active-thread-id state))]
    (when-let [step-id (blank->nil step-id)]
      (host-intent/truncate state
                            {:source :conversation
                             :action truncate-action
                             :thread-id thread-id
                             :step-id step-id}))))

(defn request-truncate
  [state step-id]
  (if (and (truncate-command-intent state step-id)
           (not (contains? (chat-model/effective-running-thread-ids state)
                           (active-thread-id state))))
    (assoc-in state paths/truncate-pending-path
              {:step-id (blank->nil step-id)})
    state))

(defn cancel-truncate
  [state]
  (assoc-in state paths/truncate-pending-path nil))

(defn confirmed-truncate-intent
  [state]
  (some->> (get-in state (conj paths/truncate-pending-path :step-id))
           (truncate-command-intent state)))

(defn fork-command-intent
  [state step-id]
  (when-let [thread-id (blank->nil (active-thread-id state))]
    (when-let [step-id (blank->nil step-id)]
      (let [turn-index (conversation-turn-index-from-step-id
                        (chat-model/active-conversation-items state thread-id)
                        step-id)]
        (when (some? turn-index)
          (host-intent/fork state
                            {:source :conversation
                             :action fork-action
                             :thread-id thread-id
                             :step-id step-id
                             :turn-index turn-index}))))))

(defn copy-step-reference-intent
  [state step-id]
  (when-let [thread-id (blank->nil (active-thread-id state))]
    (when-let [step-id (blank->nil step-id)]
      (host-intent/copy-step-reference
       state
       {:source :conversation
        :action copy-step-reference-action
        :thread-id thread-id
        :step-id step-id
        :step-reference (step-reference thread-id step-id)}))))

(defn retry-requested
  [state step-id]
  (record-command-intent state (retry-command-intent state step-id)))

(defn regenerate-requested
  [state step-id]
  (record-command-intent state (regenerate-command-intent state step-id)))

(defn fork-requested
  [state step-id]
  (record-command-intent state (fork-command-intent state step-id)))

(defn copy-step-reference-requested
  [state step-id]
  (if-let [{:keys [step-reference] :as intent}
           (copy-step-reference-intent state step-id)]
    (let [step-ref step-reference]
      (-> state
          (assoc-in paths/copied-step-reference-path step-ref)
          (record-intent intent)))
    state))

(defn clear-copied-step-reference
  [state step-reference]
  (let [step-reference (blank->nil step-reference)]
    (cond-> state
      (= step-reference (get-in state paths/copied-step-reference-path))
      (assoc-in paths/copied-step-reference-path nil))))

(def ^:private diff-context-page-size 20)

(defn expand-diff-gap-requested
  [state request-key gap-id direction]
  (let [request-key (blank->nil request-key)
        gap-id (blank->nil gap-id)
        direction (enum-keyword direction)
        gap-path (into paths/diff-context-path [request-key :gaps gap-id])]
    (if (and request-key gap-id (#{:head :all :tail} direction))
      (case direction
        :all (assoc-in state (conj gap-path :all?) true)
        :head (update-in state (conj gap-path :head) (fnil + 0) diff-context-page-size)
        :tail (update-in state (conj gap-path :tail) (fnil + 0) diff-context-page-size))
      state)))

(defn toggle-all-diff-context-requested
  [state request-key]
  (if-let [request-key (blank->nil request-key)]
    (if (true? (get-in state (into paths/diff-context-path [request-key :all?])))
      (update-in state paths/diff-context-path dissoc request-key)
      (assoc-in state (conj paths/diff-context-path request-key) {:all? true}))
    state))

(defn diff-enhancement-intent
  [state item]
  (let [thread-id (active-thread-id state)
        request-key (diff-request-key thread-id item)
        {:keys [old new]} (:ui-diff item)]
    (when request-key
      (host-intent/enhance-diff
       state
       {:source :conversation
        :action enhance-diff-action
        :thread-id thread-id
        :step-id (conversation-item/item-id item)
        :request-key request-key
        :old old
        :new new
        :file-path (item-file-path item)}))))

(defn- mark-diff-enhancement
  [state request-key value]
  (assoc-in state (conj paths/diff-enhancements-path request-key) value))

(declare toggle-tool-section-requested)

(defn toggle-tool-section-plan
  "Edit-diff enhancement has no session endpoint, so revealing a diff only
   toggles the section and never emits an intent."
  [state section-key _item _expanded?]
  {:state (toggle-tool-section-requested state section-key) :intent nil})

(defn diff-enhancement-succeeded
  [state request-key result]
  (if (and request-key
           (= :pending (get-in state (conj paths/diff-enhancements-path request-key :status))))
    (if (and (:available result)
             (or (map? (:review-diff result))
                 (map? (:syntax-diff result))))
      (mark-diff-enhancement state request-key
                             (cond-> {:status :ready}
                               (map? (:review-diff result))
                               (assoc :review-diff (:review-diff result))

                               (map? (:syntax-diff result))
                               (assoc :syntax-diff (:syntax-diff result))))
      (mark-diff-enhancement state request-key {:status :unavailable}))
    state))

(defn diff-enhancement-failed
  [state request-key]
  (if (and request-key
           (= :pending (get-in state (conj paths/diff-enhancements-path request-key :status))))
    (mark-diff-enhancement state request-key {:status :failed})
    state))

(defn toggle-tool-section-requested
  [state section-key]
  (if-let [section-key (blank->nil section-key)]
    (let [collapsed (collapsed-tool-sections state)
          collapsed? (contains? collapsed section-key)
          next-collapsed (if collapsed?
                           (disj collapsed section-key)
                           (conj collapsed section-key))]
      (-> state
          (assoc-in paths/collapsed-tool-sections-path next-collapsed)
          (record-intent {:action toggle-tool-section-action
                          :section-key section-key
                          :collapsed? (not collapsed?)})))
    state))
