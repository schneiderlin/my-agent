(ns com.zihao.agent-session-state.threads
  "One account's Threads as a reader sees them.

   The input is the account's summary map (`store/summaries`); the output is a
   bounded list of rows in the shape a model reads. Nothing here does IO, and
   nothing here loads a runtime — a list is a read of durable rows.

   Visibility follows `docs/decisions/thread-discovery.md`: a Thread sees what
   the user sees in their own list, plus itself, and asks explicitly for the rows
   the user has filed away or the forks the app hides.

   How a row names its Thread is not decided here: `thread-reference/display` is
   the one projection every reader draws, so a row, a chip and a tool receipt
   cannot disagree about which field is the handle."
  (:require [com.zihao.agent-session-state.thread-reference :as thread-reference]))

(def default-max-rows 20)
(def max-rows-limit 100)

(defn archive-tree [rows]
  ;; Archived intermediates still connect live grandchildren. Private chats
  ;; are a boundary, not an entry point into another conversation.
  (let [visible (remove :hidden? rows)
        ids (set (map :id visible))
        children (group-by :parent-session-id visible)
        roots (remove #(ids (:parent-session-id %)) visible)]
    (letfn [(branch [{:keys [id archived?]}]
              (let [branches (mapv branch (children id))]
                {:id id :archived? archived? :children branches
                 :total (reduce + (if archived? 0 1) (map :total branches))}))]
      (into {} (map (juxt :id identity))
            (mapcat #(tree-seq (comp seq :children) :children (branch %)) roots)))))

(defn- clamp [value low high fallback]
  (let [n (if (number? value) (long value) fallback)]
    (max low (min high n))))

(defn- visible?
  "The user's own list is the default view: archived Threads are filed away and
   forks are hidden from it. A Thread always sees itself."
  [{:keys [id archived? forked? hidden?]} self-id {:keys [include-archived? include-forks?]}]
  (or (= id self-id)
      (and (not hidden?) (or include-archived? (not archived?))
           (or include-forks? (not forked?)))))

(defn- relation
  "How one row stands to the reader, when that is a fact the rows can answer."
  [self-id self-parent-id {:keys [id parent-session-id]}]
  (cond
    (= id self-id) "self"
    (= parent-session-id self-id) "child"
    (and self-parent-id (= self-parent-id id)) "parent"
    (and self-parent-id (some? parent-session-id) (= self-parent-id parent-session-id)) "sibling"))

(defn- row [self-id self-parent-id summaries summary include-id?]
  (let [{:keys [thread title]} (thread-reference/display
                                 (thread-reference/of summary))
        parent (thread-reference/display
                 (thread-reference/of (get summaries (:parent-session-id summary))))]
    (not-empty
      (cond-> {:title title
               :status (some-> (:status summary) name)
               :last-active-at (:activity-at summary)}
        ;; A Thread created before handles existed is listed (the user sees it)
        ;; but says nothing it cannot back: no handle means no address.
        include-id? (assoc :thread-id (:id summary))
        thread (assoc :thread thread)
        (relation self-id self-parent-id summary)
        (assoc :relation (relation self-id self-parent-id summary))
        (:thread parent) (assoc :parent (:thread parent))
        (seq (:tags summary)) (assoc :tags (vec (:tags summary)))
        (:archived? summary) (assoc :archived true)
        (:forked? summary) (assoc :forked true)))))

(defn thread-list
  "The account's Threads as rows, newest activity first.

   Parameters:
   - `summaries` — the account's summary map, exactly `store/summaries` returns
   - `options`:
     - `:self-id` — the reading Thread; it is always visible and every row says
       how it relates (`self`, `parent`, `child`, `sibling`)
     - `:include-archived?` / `:include-forks?` — widen past the user's own list
     - `:max-rows` — clamp to this namespace's limits

   Returns `{:rows [...] :total n :truncated? bool}`, where `:total` counts the
   visible Threads before the row cap. Except for the programmatic :include-ids?
   mode, rows carry no ids: threads are addressed
   by handle, and a payload that offers ids invites a caller to pass one where a
   handle is required."
  ([summaries] (thread-list summaries {}))
  ([summaries {:keys [self-id] :as options}]
   (let [rows (->> (vals summaries)
                   (filter #(visible? % self-id options))
                   (sort-by (juxt (fn [row] (- (or (:activity-at row) 0)))
                                  (fn [row] (- (or (:created-at row) 0)))
                                  (fn [row] (str (:id row)))))
                   (keep #(row self-id (:parent-session-id (get summaries self-id)) summaries % (:include-ids? options)))
                   vec)
         limit (clamp (:max-rows options) 1 max-rows-limit default-max-rows)]
     {:rows (vec (take limit rows))
      :total (count rows)
      :truncated? (> (count rows) limit)})))
