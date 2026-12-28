(ns com.zihao.agent-runner-server.catalogue.store
  "Server-owned Runner metadata. Connection presence is never stored."
  (:require [clojure.edn :as edn]
            [clojure.string :as str]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs]
            [com.zihao.agent-sqlite.interface :as sqlite]))

(def ^:private options {:builder-fn rs/as-unqualified-lower-maps})

(defn initialize! [db]
  (when-not (:catalogue db) (sqlite/ensure-schema! db "runner_catalogue.sql")))

(defn- decode [row]
  (when row
    {:id (:id row) :user-id (:user_id row) :display-name (:name row)
     :directories (edn/read-string (:directories_edn row))}))

(defn lookup [db id]
  (if-let [read! (get-in db [:catalogue :lookup])] (read! id)
    (decode (jdbc/execute-one! db ["SELECT * FROM runner_catalogue WHERE id = ?" id] options))))

(defn rows [db user-id]
  (if-let [read! (get-in db [:catalogue :rows])] (read! user-id)
    (into {} (map (fn [row] [(:id row) (decode row)]))
      (jdbc/execute! db ["SELECT * FROM runner_catalogue WHERE user_id = ?" user-id] options))))

(defn report!
  "Commit directories and, when supplied, resolve the device name to a display name."
  [db user-id id {:keys [device-name directories] :as report}]
  (when-not (and (string? id) (not (str/blank? id))
                (or (nil? device-name) (string? device-name))
                (vector? directories)
                (every? #(and (string? %) (not (str/blank? %))) directories))
    (throw (ex-info "Invalid Runner report" {:code :invalid_runner_report})))
  (let [display-name (or (some-> device-name str/trim not-empty) "Runner")
        encoded-directories (pr-str directories)]
    (if-let [save! (get-in db [:catalogue :report!])]
      (save! user-id id (when (contains? report :device-name) display-name) directories)
    (sqlite/with-write-transaction [tx db]
      (jdbc/execute! tx
        ["INSERT OR IGNORE INTO runner_catalogue VALUES (?, ?, ?, ?)"
         id user-id display-name encoded-directories])
      (when-not (= user-id (:user-id (lookup tx id)))
        (throw (ex-info "Unknown user Runner" {:code :runner_not_found :runner-id id})))
      (jdbc/execute! tx
        ["UPDATE runner_catalogue SET name = COALESCE(?, name), directories_edn = ? WHERE id = ?"
         (when (contains? report :device-name) display-name) encoded-directories id])
      (lookup tx id)))))
