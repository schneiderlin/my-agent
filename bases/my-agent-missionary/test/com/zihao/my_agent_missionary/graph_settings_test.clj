(ns com.zihao.my-agent-missionary.graph-settings-test
  "Extraction settings are product state: these tests pin that a slot holds a
   catalogue id (never an unchecked string), that configuration is required
   before extraction, and that history is per account and newest first."
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is testing use-fixtures]]
            [com.zihao.agent-model.interface :as models]
            [com.zihao.my-agent-missionary.graph-settings :as settings]
            [com.zihao.agent-session.interface :as session]
            [next.jdbc])
  (:import [java.nio.file Files]
           [java.nio.file.attribute FileAttribute]))

(def ^:dynamic *settings* nil)

(use-fixtures :each
  (fn [run]
    (let [dir (.toFile (Files/createTempDirectory "graph-settings-"
                                                 (make-array FileAttribute 0)))
          db (session/open! (str (io/file dir "server.sqlite")))]
      (try
        ;; The only authority on model ids is the catalogue, so these tests stub
        ;; it rather than build provider rows for one lookup.
        (with-redefs [models/list-models (fn [_ _] [{:id "model-a"} {:id "model-b"}])]
          (binding [*settings* (settings/service db {:stub true})]
            (run)))
        (finally (doseq [file (reverse (file-seq dir))] (io/delete-file file true)))))))

(defn- failure-code [f]
  (try (f) nil (catch clojure.lang.ExceptionInfo error (:code (ex-data error)))))

(defn- run [id]
  {:id id :source-id "thread-1" :kind "chat" :label "Runtime lesson"
   :status "completed" :started-at 100 :duration-ms 1200
   :stages {:extractor {:model "model-a" :steps [{:input-tokens 10}]}
            :auditor {:model "model-b" :steps []}}})

(deftest nothing-extracts-until-both-slots-are-configured
  (is (= {:extractor nil :auditor nil} ((:slots *settings*) "alice")))
  (is (= :graph_models_missing (failure-code #((:require-slots! *settings*) "alice"))))
  ((:save-slots! *settings*) "alice" {:extractor "model-a" :auditor nil})
  (is (= :graph_models_missing (failure-code #((:require-slots! *settings*) "alice")))
      "one slot is not enough")
  ((:save-slots! *settings*) "alice" {:extractor "model-a" :auditor "model-b"})
  (is (= {:extractor "model-a" :auditor "model-b"}
         ((:require-slots! *settings*) "alice"))))

(deftest a-slot-must-name-a-model-in-the-catalogue
  (is (= :model_not_found
         (failure-code #((:save-slots! *settings*) "alice"
                         {:extractor "model-a" :auditor "not-a-model"}))))
  (is (= {:extractor nil :auditor nil} ((:slots *settings*) "alice"))
      "a rejected save stores nothing"))

(deftest saving-replaces-both-slots-and-nil-clears-one
  ((:save-slots! *settings*) "alice" {:extractor "model-a" :auditor "model-b"})
  ((:save-slots! *settings*) "alice" {:extractor "model-a" :auditor nil})
  (is (= {:extractor "model-a" :auditor nil} ((:slots *settings*) "alice")))
  (is (= "model-a" (:extractor ((:slots *settings*) "alice")))))

(deftest settings-are-per-account
  ((:save-slots! *settings*) "alice" {:extractor "model-a" :auditor "model-b"})
  (is (= {:extractor nil :auditor nil} ((:slots *settings*) "bob"))))

(deftest finished-runs-are-per-account-and-newest-first
  (doseq [id ["run-1" "run-2" "run-3"]]
    ((:append-history! *settings*) "alice" (run id)))
  ((:append-history! *settings*) "bob" (assoc (run "run-b") :source-id "thread-2"))
  (is (= ["run-3" "run-2" "run-1"] (mapv :id ((:history *settings*) "alice"))))
  (is (= ["run-b"] (mapv :id ((:history *settings*) "bob"))))
  (testing "a history row is the shape the browser renders"
    (is (= {:id "run-1" :source-id "thread-1" :kind "chat" :label "Runtime lesson"
            :status "completed" :started-at 100 :duration-ms 1200
            :stages {:extractor {:model "model-a" :steps [{:input-tokens 10}]}
                     :auditor {:model "model-b" :steps []}}
            :error nil :code nil :retryable false}
           (last ((:history *settings*) "alice"))))))

(deftest a-ledger-written-before-the-code-column-gains-it-without-losing-rows
  (let [dir (.toFile (Files/createTempDirectory "graph-settings-old-"
                                                (make-array FileAttribute 0)))
        path (str (io/file dir "server.sqlite"))]
    (try
      ;; The table as it shipped before a run's refusal code had a column of its
      ;; own; a second open must add the column rather than fail or drop the row.
      (let [ds (next.jdbc/get-datasource {:dbtype "sqlite" :dbname path})]
        (next.jdbc/execute! ds ["CREATE TABLE graph_run_history (
                                  id TEXT PRIMARY KEY, user_id TEXT NOT NULL,
                                  source_id TEXT NOT NULL, kind TEXT NOT NULL, label TEXT,
                                  status TEXT NOT NULL, started_at INTEGER NOT NULL,
                                  duration_ms INTEGER NOT NULL, stages_edn TEXT NOT NULL,
                                  error TEXT, retryable INTEGER NOT NULL,
                                  recorded_at INTEGER NOT NULL)"])
        (next.jdbc/execute! ds ["INSERT INTO graph_run_history
                                 (id, user_id, source_id, kind, label, status, started_at,
                                  duration_ms, stages_edn, error, retryable, recorded_at)
                                 VALUES ('run-old','alice','thread-1','chat','Lesson',
                                         'failed',100,200,'{}','boom',1,100)"]))
      (let [db (session/open! path)
            reopened (settings/service db {:stub true})]
        (is (= [{:id "run-old" :source-id "thread-1" :kind "chat" :label "Lesson"
                 :status "failed" :started-at 100 :duration-ms 200 :stages {}
                 :error "boom" :code nil :retryable true}]
               ((:history reopened) "alice"))
            "the old row survives and reads with no code")
        ((:append-history! reopened) "alice" (assoc (run "run-new") :code "audit_failed"))
        (is (= "audit_failed" (:code (first ((:history reopened) "alice"))))
            "and the new column is writable once it exists"))
      (finally (doseq [file (reverse (file-seq dir))] (io/delete-file file true))))))

(deftest a-run-record-needs-identity-status-and-timing
  (is (= :invalid_graph_run (failure-code #((:append-history! *settings*) "alice" (dissoc (run "x") :id)))))
  (is (= :invalid_graph_run (failure-code #((:append-history! *settings*) "alice" (assoc (run "x") :status nil)))))
  (is (= :invalid_graph_run (failure-code #((:append-history! *settings*) "alice" (assoc (run "x") :started-at nil)))))
  (is (= [] ((:history *settings*) "alice"))))
