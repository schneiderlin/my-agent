(ns com.zihao.my-agent-web.rf2.ui.thread-attention.model
  "Browser-owned Thread attention: which Thread is being read right now, and the
   newest canonical activity stamp this browser has already read per Thread.

   Canonical activity is the Server's summary `:activity-at` on an index row; the
   store advances it when a Round completes, when a tool result commits, and on
   terminal transitions. Every marker therefore copies a Server value, so nothing
   here compares a client clock against a Server one, and a marker can never be
   'ahead' of the row it describes.

   A marker is written when this browser first sees the row and is thereafter
   advanced only for the Thread being read, so the record answers one question:
   what activity has this browser had the chance to read? The fold that maintains
   it runs whenever one of its inputs changes — see `sync-state`.

   This module owns the *markers* only. Which Thread counts as being read is
   derived at read time by the shared selector from the active Thread plus
   `paths/hidden-path`, so a page that loads before the index does not need a
   second, storable copy of that fact."
  (:require
   [clojure.string :as str]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.my-agent-web.rf2.ui.thread-attention.paths :as paths]))

(def empty-attention
  {:seen-at {}})

(defn reading-thread-id
  "The Thread this client is reading right now: the active Thread, unless the page
   is hidden, in which case the person cannot be looking at it."
  [active-thread-id hidden?]
  (let [active-thread-id (some-> active-thread-id str)]
    (when (and (not hidden?) (not (str/blank? active-thread-id)))
      active-thread-id)))

(defn- advance
  "Markers only move forward; a late or replayed patch must not un-read activity."
  [seen-at activity-at]
  (cond
    (nil? activity-at) seen-at
    (nil? seen-at) activity-at
    :else (max seen-at activity-at)))

(defn- marker
  [seen-at activity-at reading?]
  (if reading?
    (advance seen-at activity-at)
    ;; A Thread this browser has never seen is taken as already read, so an
    ;; import, another device, or a row that predates this feature arrives quiet.
    (or seen-at activity-at)))

(defn- rows->seen-at
  "Stamp every listed row once and advance the one being read.

   A row with no marker yet is being seen for the first time, so it takes the
   activity it already has: history, another device's Thread, and a Thread that
   appeared between two folds all arrive quiet. From then on the marker only
   moves for the Thread being read, so work that lands in a Thread you are not
   reading stays unread."
  [rows seen-at reading-id]
  (into {}
        (map (fn [{:keys [id activity-at]}]
               [id (marker (get seen-at id) activity-at (= id reading-id))]))
        rows))

(defn- list-rows
  "The rows the Thread list shows, read straight from the index.

   The same filter `session/presentation-state` applies, without the rest of that
   projection: a marker map is bounded by this list, and the fold now runs
   whenever the index changes, so it must not pay for sorting and catalogues."
  [db]
  (->> (vals (:sessions (session/data db session/index-key)))
       (remove #(or (:archived? %) (:hidden? %)))))

(defn sync-state
  "Fold the current index rows and the reading Thread into `[:ui
   :thread-attention]`.

   Its three inputs are the whole answer, so it runs when any of them changes: a
   row appears in the index (stamped then, which is what makes its later work
   unread), the open Thread changes, or the page gains or loses visibility. That
   keeps the reading Thread's marker current at every moment, so leaving a Thread
   needs no fold of its own. Rows the index no longer lists lose their marker,
   which keeps the browser copy bounded by the list itself.

   Nothing happens before the index has its first snapshot: an empty row set is
   not the same fact as an account with no Threads, and folding early would drop
   every restored marker."
  [db]
  (if-not (= :success (:status (session/resource db session/index-key)))
    db
    (let [reading-id (reading-thread-id (:active-thread-id db)
                                       (get-in db paths/hidden-path))]
      (assoc-in db paths/attention-path
                {:seen-at (rows->seen-at (list-rows db)
                                         (get-in db (conj paths/attention-path
                                                          :seen-at))
                                         reading-id)}))))

(defn seen-at
  "The read position to persist for this account."
  [db]
  (get-in db (conj paths/attention-path :seen-at) {}))

(defn restore
  "Replace the read position with one restored from this browser. Replacing rather
   than merging keeps a different account's markers out of this session."
  [db seen-at]
  (assoc-in db paths/attention-path
            (assoc empty-attention
                   :seen-at (into {}
                                  (keep (fn [[thread-id activity-at]]
                                          (when (and (string? thread-id)
                                                     (number? activity-at))
                                            [thread-id activity-at])))
                                  (or seen-at {})))))
