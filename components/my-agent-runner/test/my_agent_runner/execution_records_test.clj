(ns my-agent-runner.execution-records-test
  (:require [babashka.fs :as fs]
            [clojure.test :refer [deftest is run-tests]]
            [db.sqlite :as sqlite]
            [my-agent-runner.execution-records :as records]
            [com.zihao.agent-runner-wire.wire :as wire]
            [com.zihao.agent-runner-wire.result :as result]))

(def payload {:kind "succeeded" :output "中文\n'quoted'" :diff {:old "a" :new "b"}
              :image {:name "image.png" :media_type "image/png" :data_base64 "AQID"}
              :shell {:id "p" :offset 3 :status :exited :exit-code 0}})
(def interrupted (result/failure :execution_interrupted "Side effects unknown; not rerun"))
(def corrupted (result/failure :execution_record_corrupted
                 "Stored execution data was corrupted before this Runner upgrade; the original result cannot be recovered."))

(defn- create-legacy-ledger! [path]
  (let [db (sqlite/open path)]
    (try
      (sqlite/query db "CREATE TABLE runner_identity (id TEXT PRIMARY KEY)" [])
      (sqlite/query db "INSERT INTO runner_identity VALUES ('runner-a')" [])
      (sqlite/query db "CREATE TABLE runner_executions (
                         execution_key TEXT PRIMARY KEY, request_edn TEXT NOT NULL,
                         state TEXT NOT NULL CHECK (state IN ('running','completed','delivered')),
                         result_edn TEXT,
                         CHECK ((state = 'completed' AND result_edn IS NOT NULL)
                            OR (state != 'completed' AND result_edn IS NULL)))" [])
      (sqlite/query db "INSERT INTO runner_executions VALUES (?, ?, 'completed', ?)"
                    [(pr-str [1]) (pr-str {:id 1}) (pr-str payload)])
      (sqlite/query db "INSERT INTO runner_executions VALUES (?, ?, 'completed', ?)"
                    [(pr-str [2]) (pr-str {:id 2})
                     (str "{:kind \"succeeded\", :output \"before" (char 0) "after\"}")])
      (finally (sqlite/close db)))))

(deftest independent-v2-ledger-and-identity
  (let [root (fs/create-temp-dir {:prefix "runner-ledgers-"})]
    (try
      (spit (str (fs/path root "executions.sqlite")) "v1")
      (is (not= (records/ledger-path root "a") (records/ledger-path root "b")))
      (let [path (records/ledger-path root "a") store (records/open path "a")]
        (records/close! store)
        (is (thrown? Exception (records/open path "b"))))
      (is (= "v1" (slurp (str (fs/path root "executions.sqlite")))))
      (finally (fs/delete-tree root)))))

(deftest long-ledger-path-survives-reopen
  (let [root (fs/create-temp-dir {:prefix "runner-long-"})
        padding (- 257 (count (records/ledger-path root "a")) 1)
        dir (fs/path root (apply str (repeat (max 1 padding) "x")))]
    (try
      (let [path (records/ledger-path dir "a")
            store (records/open path "a")]
        (try
          (records/accept! store [1] {:id 1})
          (records/store-result! store [1] payload)
          (finally (records/close! store)))
        (is (fs/exists? path))
        (let [reopened (records/open path "a")]
          (try
            (is (= payload (get-in (records/lookup reopened [1]) [:response :result])))
            (finally (records/close! reopened)))))
      (finally (fs/delete-tree root)))))

(deftest durable-structured-result-and-ack-retains-identity
  (let [store (records/open ":memory:" "a") key ["s" 1 2 "tool"] request {:call {:name "read"}}]
    (try
      (records/accept! store key request)
      (records/acknowledge! store key)
      (is (= :running (get-in (records/lookup store key) [:response :state])))
      (records/store-result! store key payload)
      (is (= [{:key key :result payload}] (records/pending-results store)))
      (records/store-result! store key (assoc payload :output "late replacement"))
      (is (= payload (get-in (records/lookup store key) [:response :result])))
      (records/acknowledge! store key)
      (records/acknowledge! store key)
      (is (= {:request request :response {:state :delivered}} (records/lookup store key)))
      (is (empty? (records/pending-results store)))
      (is (= [{:result_edn nil :result_wire_bytes nil}]
             (sqlite/query (:db store) "SELECT result_edn, result_wire_bytes FROM runner_executions" [])))
      (finally (records/close! store)))))

(deftest blob-schema-preserves-nul-bytes
  (let [store (records/open ":memory:" "a")
        key ["s" 1 2 "tool"]
        request {:call {:name "bash" :args {:command (str "a" (char 0) "b")}}}
        stored-result (assoc payload :output (str "before" (char 0) "after"))]
    (try
      (records/accept! store key request)
      (records/store-result! store key stored-result)
      (let [row (first (sqlite/query (:db store)
                         "SELECT typeof(request_edn) AS request_type,
                                 typeof(result_edn) AS result_type
                            FROM runner_executions" []))]
        (is (= {:request_type "blob" :result_type "blob"} row))
        (is (= stored-result (get-in (records/lookup store key) [:response :result]))))
      (is (= 2 (:user_version (first (sqlite/query (:db store) "PRAGMA user_version" [])))))
      (finally (records/close! store)))))

(deftest schema-one-backfills-only-completed-results
  (let [root (fs/create-temp-dir {:prefix "runner-schema-one-"})
        path (str (fs/path root "ledger.sqlite"))
        size (alength (.getBytes (wire/encode payload) "UTF-8"))]
    (try
      (let [db (sqlite/open path)]
        (try
          (sqlite/query db "CREATE TABLE runner_executions (execution_key TEXT PRIMARY KEY, request_edn BLOB, state TEXT, result_edn BLOB)" [])
          (sqlite/query db "PRAGMA user_version = 1" [])
          (doseq [[id state] [[1 "completed"] [2 "delivered"] [3 "running"]]]
            (sqlite/query db "INSERT INTO runner_executions VALUES (?, ?, ?, ?)"
                          [(pr-str [id]) (.getBytes (pr-str {:id id}) "UTF-8") state
                           (when (= id 1) (.getBytes (pr-str payload) "UTF-8"))]))
          (finally (sqlite/close db))))
      (let [store (records/open path "runner-a")]
        (try
          (is (= [size nil nil] (mapv :result_wire_bytes (sqlite/query (:db store)
                                 "SELECT result_wire_bytes FROM runner_executions ORDER BY execution_key" []))))
          (is (= {:request {:id 1} :response {:state :result-available :size size}}
                 (records/lookup store [1] (dec size))))
          (is (= payload (get-in (records/lookup store [1] size) [:response :result])))
          (is (= :delivered (get-in (records/lookup store [2]) [:response :state])))
          (records/fail-incomplete! store interrupted)
          (is (= :result-available (get-in (records/lookup store [3] 1) [:response :state])))
          (finally (records/close! store))))
      (finally (fs/delete-tree root)))))

(deftest legacy-text-ledger-migrates-once-and-recovers-corruption
  (let [root (fs/create-temp-dir {:prefix "runner-ledger-migration-"})
        path (str (fs/path root "executions.sqlite"))]
    (try
      (create-legacy-ledger! path)
      (let [store (records/open path "runner-a")]
        (try
          (is (= payload (get-in (records/lookup store [1]) [:response :result])))
          (is (= corrupted (get-in (records/lookup store [2]) [:response :result])))
          (is (= [{:request_type "blob" :result_type "blob"}
                  {:request_type "blob" :result_type "blob"}]
                 (sqlite/query (:db store)
                   "SELECT typeof(request_edn) AS request_type,
                           typeof(result_edn) AS result_type
                      FROM runner_executions ORDER BY execution_key" [])))
          (finally (records/close! store))))
      (let [reopened (records/open path "runner-a")]
        (try
          (is (= corrupted (get-in (records/lookup reopened [2]) [:response :result])))
          (finally (records/close! reopened))))
      (finally (fs/delete-tree root)))))

(deftest external-events-survive-ledger-reopen
  (let [root (fs/create-temp-dir {:prefix "external-ledger-"})
        path (records/ledger-path root "a")
        final {:kind "item.final" :text "Answer"}
        ended {:kind "execution.ended" :status "completed"}]
    (try
      (let [store (records/open path "a")]
        (try
          (records/accept-external! store "thread" "finished")
          (records/append-external! store "thread" "finished" final)
          (records/append-external! store "thread" "finished" ended)
          (records/accept-external! store "thread" "unfinished")
          (records/append-external! store "thread" "unfinished" final)
          (finally (records/close! store))))
      (let [store (records/open path "a")]
        (try
          (is (= {:execution_state "finished" :events [{:sequence 2 :item ended}]}
                 (records/poll-external store "thread" "finished" 1)))
          (is (= {:execution_state "interrupted" :events [{:sequence 1 :item final}]}
                 (records/poll-external store "thread" "unfinished" 0)))
          (is (= {:execution_state "missing" :events []}
                 (records/poll-external store "other-thread" "finished" 0)))
          (finally (records/close! store))))
      (finally (fs/delete-tree root)))))

(defn -main [& [mode path phase]]
  (if (or (nil? mode) (= "unit" mode))
    (let [{:keys [fail error]} (run-tests 'my-agent-runner.execution-records-test)]
      (shutdown-agents) (when (pos? (+ fail error)) (System/exit 1)))
    (let [store (records/open path "runner-a")]
      (try
        (case mode
          "seed" (do (records/accept! store [1] {:id 1})
                     (records/accept! store [2] {:id 2})
                     (records/store-result! store [2] payload)
                     (records/accept! store [3] {:id 3})
                     (records/store-result! store [3] payload)
                     (records/acknowledge! store [3])
                     (System/exit 0))
          "resume" (do (assert (= payload (get-in (records/lookup store [2]) [:response :result])))
                       (records/fail-incomplete! store interrupted)
                       (assert (= interrupted (get-in (records/lookup store [1]) [:response :result])))
                       (doseq [key [[1] [2]]] (records/acknowledge! store key)))
          "verify" (do (doseq [key [[1] [2] [3]]]
                         (assert (= {:state :delivered} (:response (records/lookup store key)))))
                       (assert (empty? (records/pending-results store))))
          "write-failure" (do
                            (when (contains? #{"result" "ack"} phase) (records/accept! store [4] {:id 4}))
                            (when (= "ack" phase) (records/store-result! store [4] payload))
                            (sqlite/query (:db store) "PRAGMA query_only = ON" [])
                            (try (case phase
                                   "result" (records/store-result! store [4] payload)
                                   "ack" (records/acknowledge! store [4])
                                   (records/accept! store [4] {:id 4}))
                                 (catch Throwable _))
                            (spit (str path ".continued") "unsafe") (System/exit 9))
          "verify-write-failure" (assert (= (case phase "result" :running "ack" :completed nil)
                                            (get-in (records/lookup store [4]) [:response :state])))
          (throw (ex-info "Unknown mode" {:mode mode})))
        (finally (records/close! store))))))
