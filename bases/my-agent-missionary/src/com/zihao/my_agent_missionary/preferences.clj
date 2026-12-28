(ns com.zihao.my-agent-missionary.preferences
  "Account preferences. Legacy theme ids are read only as a design-system fallback."
  (:require [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs]
            [com.zihao.agent-sqlite.interface :as sqlite]))

(defn- ensure-schema! [db]
  (sqlite/with-write-lock db
    (jdbc/execute! db ["CREATE TABLE IF NOT EXISTS product_preferences (user_id TEXT PRIMARY KEY)"])
    (let [columns (set (map (comp keyword :name)
                            (jdbc/execute! db ["PRAGMA table_info(product_preferences)"]
                                           {:builder-fn rs/as-unqualified-lower-maps})))]
      (doseq [[column type]
              [[:enter_to_send "INTEGER NOT NULL DEFAULT 1"]
               [:auto_thread_title "INTEGER NOT NULL DEFAULT 1"]
               ;; NULL distinguishes a legacy account from an explicit Classic choice.
               [:design_system "TEXT"]]]
        (when-not (contains? columns column)
          (jdbc/execute! db [(str "ALTER TABLE product_preferences ADD COLUMN "
                                  (name column) " " type)])))
      (contains? columns :theme_id))))

(defn service [db]
  (let [store (:preferences db)
        legacy? (when-not store (ensure-schema! db))
        query (str "SELECT enter_to_send, auto_thread_title, design_system"
                   (when legacy? ", theme_id")
                   " FROM product_preferences WHERE user_id=?")
        read! (fn [db uid]
                (let [row (if store ((:read! store) uid)
                            (jdbc/execute-one! db [query uid] {:builder-fn rs/as-unqualified-lower-maps}))]
                  {:enter_to_send (not (contains? #{false 0} (:enter_to_send row)))
                   :auto_thread_title (not (contains? #{false 0} (:auto_thread_title row)))
                   :design_system (case (:design_system row)
                                    "minimal" "minimal"
                                    "graphite" "graphite"
                                    nil (if (= "graphite" (:theme_id row)) "graphite" "classic")
                                    "classic")}))]
    {:read! (partial read! db)
     :update!
     (fn [uid patch]
       (when-not (and (map? patch)
                      (seq patch)
                      (every? (fn [[k v]]
                                (case k
                                  (:enter_to_send :auto_thread_title) (boolean? v)
                                  :design_system (contains? #{"classic" "graphite" "minimal"} v)
                                  false))
                              patch))
         (throw (ex-info "Invalid preferences" {:status 422 :code :invalid_preferences})))
       (if store
         (do ((:update! store) uid patch) (read! db uid))
         (sqlite/with-write-transaction [tx db]
         (let [{:keys [enter_to_send auto_thread_title]} (merge (read! tx uid) patch)]
           (jdbc/execute! tx
                          ["INSERT INTO product_preferences(user_id, enter_to_send,
                                                            auto_thread_title, design_system)
                            VALUES (?,?,?,?) ON CONFLICT(user_id) DO UPDATE SET
                            enter_to_send=excluded.enter_to_send,
                            auto_thread_title=excluded.auto_thread_title,
                            design_system=COALESCE(excluded.design_system, product_preferences.design_system)"
                           uid (if enter_to_send 1 0)
                           (if auto_thread_title 1 0) (:design_system patch)])
           (read! tx uid)))))}))
