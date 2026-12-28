(ns com.zihao.agent-session.tag
  "Account-owned Thread tags: one private vocabulary per account plus its
   many-to-many assignment to that account's Threads.

   The vocabulary is relational state, not a summary field: renaming rewrites one
   row and every Thread follows, deleting erases the assignments in the same
   transaction. A Thread row carries tag *ids* only, so the session summary read
   attaches them from these tables and a stored summary blob never keeps a copy
   that could drift.

   Every write publishes the same `{session-id {:tags ids}}` patch the session
   index already folds. A browser that is not looking loses nothing: its next
   snapshot reads the tables, so an offline index cannot miss a membership
   change."
  (:require [clojure.string :as str]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs]
            [com.zihao.agent-sqlite.interface :as sqlite]))

(def ^:private sql-options {:builder-fn rs/as-unqualified-lower-maps})

(def max-name-length
  "Long enough for a phrase, short enough to stay a chip."
  32)

(def max-tags-per-thread 20)
(def max-tags-per-account 200)

(def colors
  "The palette a tag may name. The Server owns the list so every client renders
   the same keys; the appearance document stays the only color authority, which
   is why the palette stops at the semantic tokens it actually ships."
  ["gray" "red" "orange" "green" "blue" "purple"])

(defn- now [{:keys [clock] :or {clock #(System/currentTimeMillis)}}] (clock))

(defn- notify! [{:keys [changed!]} user-id patch]
  (when (and changed! (seq patch)) (changed! user-id patch)))

(defn- fail! [status code message]
  (throw (ex-info (or message (name code)) {:status status :code code})))

(defn- tag-view [{:keys [id name color]}] {:id id :name name :color color})

(defn tag-order
  "Case-insensitive alphabetical, with the stored spelling breaking ties, so two
   tags that differ only in case keep a stable order."
  [{:keys [name]}]
  [(str/lower-case (str name)) (str name)])

(defn normalize-name! [value]
  (let [name (when (string? value) (str/trim value))]
    (when-not (and (seq name) (<= (count name) max-name-length))
      (fail! 422 :invalid_tag
              (str "A tag name must be 1 to " max-name-length " characters")))
    name))

(defn normalize-color! [value]
  (when-not (contains? (set colors) value)
    (fail! 422 :invalid_tag "Unknown tag color"))
  value)

(defn session-tag-ids
  "One Thread's tag ids in vocabulary order, read at the caller's snapshot."
  [db session-id]
  (->> (jdbc/execute! db
         ["SELECT t.id, t.name FROM session_tags st
           JOIN account_tags t ON t.id = st.tag_id
           WHERE st.session_id = ?" session-id] sql-options)
       (sort-by tag-order)
       (mapv :id)))

(defn catalog
  "One account's vocabulary in picker order."
  [db user-id]
  (when-not (and (string? user-id) (not (str/blank? user-id)))
    (fail! 422 :user_required "A user id is required"))
  (->> (jdbc/execute! db
         ["SELECT id, name, color FROM account_tags WHERE user_id = ?" user-id]
         sql-options)
       (sort-by tag-order)
       (mapv tag-view)))

(defn session-tag-ids-by-user
  "Every Thread's tag ids for one account: the shape the session index snapshot
   attaches to its rows. One query per reader, never one per Thread."
  [db user-id]
  (->> (jdbc/execute! db
         ["SELECT st.session_id, t.id, t.name FROM session_tags st
           JOIN account_tags t ON t.id = st.tag_id
           WHERE t.user_id = ?" user-id] sql-options)
       (sort-by tag-order)
       (reduce (fn [acc {:keys [session_id id]}]
                 (update acc session_id (fnil conj []) id))
               {})))

(defn session-tags
  "Every Thread's resolved tags, across accounts: the administrator page reads
   other owners' vocabularies and so cannot use one caller's catalog."
  [db]
  (->> (jdbc/execute! db
         ["SELECT st.session_id, t.id, t.name, t.color FROM session_tags st
           JOIN account_tags t ON t.id = st.tag_id"] sql-options)
       (sort-by tag-order)
       (reduce (fn [acc {:keys [session_id] :as row}]
                 (update acc session_id (fnil conj []) (tag-view row)))
               {})))

(defn create!
  "Add one tag to the account's vocabulary. An omitted color takes the next
   palette slot so a new tag is never invisible in a list of chips."
  [db user-id {:keys [name color]} options]
  (let [name (normalize-name! name)]
    (sqlite/with-write-lock db
      (jdbc/with-transaction [tx db]
        (when (jdbc/execute-one! tx
                ["SELECT id FROM account_tags WHERE user_id = ? AND name = ?" user-id name]
                sql-options)
          (fail! 409 :tag_exists "A tag with that name already exists"))
        (let [used (or (:n (jdbc/execute-one! tx
                             ["SELECT COUNT(*) AS n FROM account_tags WHERE user_id = ?" user-id]
                             sql-options)) 0)]
          (when (>= used max-tags-per-account)
            (fail! 409 :tag_limit_reached "This account has reached its tag limit"))
          (let [id (str (random-uuid))
                color (normalize-color! (or color (nth colors (mod used (count colors)))))]
            (jdbc/execute! tx
                           ["INSERT INTO account_tags (id, user_id, name, color, created_at)
                             VALUES (?, ?, ?, ?, ?)"
                            id user-id name color (now options)])
            (tag-view {:id id :name name :color color})))))))

(defn update!
  "Rename or recolor one tag. `request` carries the fields to change; a Thread's
   membership is untouched, because it addresses the tag by id."
  [db user-id tag-id request _options]
  (sqlite/with-write-lock db
    (jdbc/with-transaction [tx db]
      (let [current (jdbc/execute-one! tx
                      ["SELECT id, name, color FROM account_tags WHERE id = ? AND user_id = ?"
                       tag-id user-id] sql-options)]
        (when-not current (fail! 404 :tag_not_found "Unknown tag"))
        (let [name (if (contains? request :name)
                     (normalize-name! (:name request))
                     (:name current))
              color (if (contains? request :color)
                      (normalize-color! (:color request))
                      (:color current))]
          (when (and (not= name (:name current))
                     (jdbc/execute-one! tx
                       ["SELECT id FROM account_tags WHERE user_id = ? AND name = ? AND id <> ?"
                        user-id name tag-id] sql-options))
            (fail! 409 :tag_exists "A tag with that name already exists"))
          (when-not (= [name color] [(:name current) (:color current)])
            (jdbc/execute! tx
                           ["UPDATE account_tags SET name = ?, color = ? WHERE id = ? AND user_id = ?"
                            name color tag-id user-id]))
          (tag-view {:id tag-id :name name :color color}))))))

(defn delete!
  "Erase one tag and every assignment of it. Affected Threads are published with
   their remaining tag ids, so a live list drops the chip without a refetch."
  [db user-id tag-id options]
  (let [patches
        (sqlite/with-write-lock db
          (jdbc/with-transaction [tx db]
            (when-not (jdbc/execute-one! tx
                        ["SELECT id FROM account_tags WHERE id = ? AND user_id = ?"
                         tag-id user-id] sql-options)
              (fail! 404 :tag_not_found "Unknown tag"))
            (let [affected (mapv :session_id
                                 (jdbc/execute! tx
                                   ["SELECT session_id FROM session_tags WHERE tag_id = ? ORDER BY session_id"
                                    tag-id] sql-options))]
              (jdbc/execute! tx ["DELETE FROM session_tags WHERE tag_id = ?" tag-id])
              (jdbc/execute! tx ["DELETE FROM account_tags WHERE id = ? AND user_id = ?" tag-id user-id])
              ;; Read the remaining membership inside the same transaction, so a
              ;; published patch never describes a tag set the tables rejected.
              (into (array-map)
                    (map (fn [session-id] [session-id {:tags (session-tag-ids tx session-id)}]))
                    affected))))]
    (notify! options user-id patches)
    {:deleted true :thread-ids (vec (keys patches))}))

(defn validate-ids! [tag-ids]
  (when-not (and (vector? tag-ids) (every? string? tag-ids))
    (fail! 400 :invalid_tag "tag ids must be a vector of strings"))
  (when-not (= (count tag-ids) (count (distinct tag-ids)))
    (fail! 400 :invalid_tag "tag ids must be distinct"))
  (when (> (count tag-ids) max-tags-per-thread)
    (fail! 422 :tag_limit_reached
            (str "A Thread can carry at most " max-tags-per-thread " tags"))))

(defn set-session-tags!
  "Replace one Thread's tag set. Ownership is judged on both sides: the Thread
   must belong to the caller and every tag must come from the caller's
   vocabulary, so an id from another account cannot be attached."
  [db user-id session-id tag-ids options]
  (validate-ids! tag-ids)
  (let [ids
        (sqlite/with-write-lock db
          (jdbc/with-transaction [tx db]
            (let [session (jdbc/execute-one! tx
                            ["SELECT user_id FROM session_summaries WHERE id = ?" session-id]
                            sql-options)]
              (when-not (and session (= user-id (:user_id session)))
                (fail! 404 :session_not_found "Unknown user session"))
              (when (seq tag-ids)
                (let [owned (into #{}
                                  (map :id)
                                  (jdbc/execute! tx
                                    (into [(str "SELECT id FROM account_tags WHERE user_id = ? AND id IN ("
                                                (str/join "," (repeat (count tag-ids) "?")) ")")
                                           user-id]
                                          tag-ids)
                                    sql-options))]
                  (when-not (= (count owned) (count tag-ids))
                    (fail! 404 :tag_not_found "Unknown tag"))))
              (jdbc/execute! tx ["DELETE FROM session_tags WHERE session_id = ?" session-id])
              (doseq [tag-id tag-ids]
                (jdbc/execute! tx
                               ["INSERT INTO session_tags (session_id, tag_id) VALUES (?, ?)"
                                session-id tag-id]))
              (session-tag-ids tx session-id))))]
    (notify! options user-id {session-id {:tags ids}})
    {:tag-ids ids}))
