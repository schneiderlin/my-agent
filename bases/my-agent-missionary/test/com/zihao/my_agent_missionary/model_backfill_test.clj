(ns com.zihao.my-agent-missionary.model-backfill-test
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-session.store :as store]
            [com.zihao.my-agent-missionary.model-backfill :as backfill]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs])
  (:import [java.nio.file Files]
           [java.nio.file.attribute FileAttribute]))

(defn- with-db [f]
  (let [dir (.toFile (Files/createTempDirectory "model-backfill" (make-array FileAttribute 0)))]
    (try (f (str (io/file dir "server.sqlite")))
         (finally (doseq [file (reverse (file-seq dir))] (io/delete-file file))))))

(defn- summary-of [path id]
  (let [db (jdbc/get-datasource {:dbtype "sqlite" :dbname path :busy_timeout 5000})]
    (some-> (first (jdbc/execute! db ["SELECT summary_edn FROM session_summaries WHERE id = ?" id]
                                  {:builder-fn rs/as-unqualified-lower-maps}))
            :summary_edn
            edn/read-string)))

(deftest backfill-freezes-the-model-into-existing-rows-and-is-idempotent
  (with-db
    (fn [path]
      (let [db (store/open! path)]
        ;; A row created before the frozen model projection existed.
        (store/create! db "legacy" {:user-id "u" :agent-id "dev-agent"
                                   :config {:model-id "model-a" :remote-model "kimi-remote"}}))
      (is (nil? (:model-id (summary-of path "legacy"))))
      (is (= 1 (:would-update (backfill/backfill! path nil {:dry-run? true}))))
      (is (nil? (:model-id (summary-of path "legacy"))) "a dry run writes nothing")
      (let [report (backfill/backfill! path nil {})]
        (is (= 1 (:updated report)))
        (is (empty? (:no-frozen-model report)))
        (is (= {:model-id "model-a" :model-label "kimi-remote"}
               (select-keys (summary-of path "legacy") [:model-id :model-label]))))
      (is (= 1 (:already-frozen (backfill/backfill! path nil {}))))
      (is (= {:model-id "model-a" :model-label "kimi-remote"}
             (select-keys (summary-of path "legacy") [:model-id :model-label]))))))

(deftest backfill-reports-sessions-without-a-frozen-model
  (with-db
    (fn [path]
      (let [db (store/open! path)]
        (store/create! db "unmodelled" {:user-id "u" :agent-id "dev-agent" :config {}}))
      (let [report (backfill/backfill! path nil {})]
        (is (= ["unmodelled"] (:no-frozen-model report)))
        (is (zero? (:updated report)))))))

(deftest model-fields-prefer-a-catalogue-name-and-require-a-frozen-id
  (testing "a catalogue name wins; otherwise the frozen fields decide"
    (is (= {:model-id "m" :model-label "Kimi"}
           (backfill/model-fields {:model-id "m" :remote-model "kimi-remote"} {"m" "Kimi"})))
    (is (= {:model-id "m" :model-label "kimi-remote"}
           (backfill/model-fields {:model-id "m" :remote-model "kimi-remote"} {})))
    (is (= {:model-id "m" :model-label "m"}
           (backfill/model-fields {:model-id "m"} {}))))
  (testing "no frozen model id means nothing to freeze"
    (is (nil? (backfill/model-fields {} {})))
    (is (nil? (backfill/model-fields nil {})))))
