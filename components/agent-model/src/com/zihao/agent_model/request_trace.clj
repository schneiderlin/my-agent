(ns com.zihao.agent-model.request-trace
  "Account-scoped, content-addressed snapshots of inputs handed to the relay."
  (:require [clojure.edn :as edn]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs])
  (:import [java.nio.charset StandardCharsets]
           [java.security MessageDigest]
           [java.util HexFormat]))

(def ^:private sql {:builder-fn rs/as-unqualified-lower-maps})

(defn open! [path]
  (let [db (jdbc/get-datasource {:dbtype "sqlite" :dbname path :busy_timeout 5000})]
    (jdbc/execute! db ["CREATE TABLE IF NOT EXISTS request_blocks (
                        owner TEXT NOT NULL, hash TEXT NOT NULL, data TEXT NOT NULL, PRIMARY KEY (owner, hash))"])
    (jdbc/execute! db ["CREATE TABLE IF NOT EXISTS request_inputs (
                        owner TEXT NOT NULL, session TEXT NOT NULL, seq INTEGER NOT NULL,
                        turn INTEGER NOT NULL, round INTEGER NOT NULL, request TEXT NOT NULL,
                        frame TEXT NOT NULL, keep INTEGER NOT NULL, tail TEXT NOT NULL,
                        PRIMARY KEY (owner, session, seq))"])
    db))

(defn- block [value]
  (let [data (pr-str value)]
    [(.formatHex (HexFormat/of) (.digest (MessageDigest/getInstance "SHA-256")
                                       (.getBytes data StandardCharsets/UTF_8))) data]))

(defn- chain [db owner session upto]
  (jdbc/execute! db ["SELECT seq, frame, keep, tail FROM request_inputs
                      WHERE owner=? AND session=? AND seq<=? AND seq>=coalesce(
                        (SELECT max(seq) FROM request_inputs WHERE owner=? AND session=? AND seq<=? AND keep=0), 0)
                      ORDER BY seq" owner session upto owner session upto] sql))

(defn- references [rows]
  (reduce (fn [ids {:keys [keep tail]}] (into (subvec ids 0 keep) (edn/read-string tail))) [] rows))

(defn record! [db {:keys [owner session turn round request frame messages]}]
  (let [frame (block frame) blocks (mapv block messages) ids (mapv first blocks)]
    ;; One write transaction for both data and index. Serialize writers within
    ;; the owning Server before they derive a delta from the previous row.
    (locking db
      (jdbc/with-transaction [tx db]
        (let [last-seq (or (:seq (jdbc/execute-one! tx ["SELECT max(seq) AS seq FROM request_inputs WHERE owner=? AND session=?"
                                                       owner session] sql)) 0)
              n (inc last-seq)
              previous (if (zero? (mod n 64)) [] (references (chain tx owner session last-seq)))
              keep (count (take-while true? (map = previous ids)))]
          (doseq [[hash data] (distinct (into [frame] (subvec blocks keep)))]
            (jdbc/execute-one! tx ["INSERT OR IGNORE INTO request_blocks VALUES (?, ?, ?)" owner hash data]))
          (jdbc/execute-one! tx ["INSERT INTO request_inputs VALUES (?,?,?,?,?,?,?,?,?)"
                                 owner session n turn round request (first frame) keep (pr-str (subvec ids keep))]))))))

(defn read-round [db owner session turn round]
  (jdbc/with-transaction [tx db]
    (let [read-block (memoize
                       (fn [hash]
                         (edn/read-string (:data (jdbc/execute-one! tx ["SELECT data FROM request_blocks WHERE owner=? AND hash=?"
                                                                       owner hash] sql)))))]
      (mapv (fn [{:keys [seq request frame]}]
              {:request-id request :frame (read-block frame)
               :messages (mapv read-block (references (chain tx owner session seq)))})
            (jdbc/execute! tx ["SELECT seq, request, frame FROM request_inputs
                                WHERE owner=? AND session=? AND turn=? AND round=? ORDER BY seq"
                               owner session turn round] sql)))))
