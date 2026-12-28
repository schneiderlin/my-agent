(ns com.zihao.agent-runner-server.catalogue-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is use-fixtures]]
            [missionary.core :as m]
            [com.zihao.agent-net.interface :as channel]
            [next.jdbc :as jdbc]
            [com.zihao.agent-runner-server.interface :as catalogue]
            [com.zihao.agent-runner-server.catalogue.state :as state]
            [com.zihao.agent-runner-server.registry :as registry]
            [com.zihao.agent-runner-server.server :as server])
  (:import [java.nio.file Files]
           [java.util.concurrent LinkedBlockingQueue TimeUnit]))

(def ^:dynamic *path* nil)

(use-fixtures :each
  (fn [test!]
    (let [dir (.toFile (Files/createTempDirectory "runner-catalogue-"
                        (make-array java.nio.file.attribute.FileAttribute 0)))]
      (try
        (binding [*path* (.getPath (io/file dir "server.sqlite"))] (test!))
        (finally (doseq [file (reverse (file-seq dir))] (io/delete-file file)))))))

(defn- database [] (jdbc/get-datasource {:dbtype "sqlite" :dbname *path*}))
(def report {:device-name "  Workstation  " :directories ["/workspace" "/other"]})
(defn- take! [^LinkedBlockingQueue queue]
  (or (.poll queue 1 TimeUnit/SECONDS) (throw (ex-info "Expected signal transfer" {}))))
(defn- observe! [host]
  (let [values (LinkedBlockingQueue.)]
    {:values values
     :cancel! ((m/reduce (fn [_ v] (.offer values v)) nil (:signal host))
               (fn [_]) #(.offer values %))}))
(defn- connect! [host]
  ((:connect! host) "r" (channel/text (fn [_ ok _] (ok)) (fn []))))

(deftest committed-reports-survive-server-restart-without-presence
  (let [runners (atom {}) service (catalogue/catalogue-service (database) runners)
        host ((:for-user service) "alice")]
    (try
      ((:report! host) "r" report)
      (let [link (connect! host)]
        (try
          (is (true? (get-in ((:snapshot host)) ["r" :online?])))
          ;; Simulate a new Server registry and a reopened datasource while the
          ;; old process still has its connection. Presence cannot cross restart.
          (let [restarted (catalogue/catalogue-service (database) (atom {}))
                again ((:for-user restarted) "alice")]
            (try
              (is (= {"r" {:id "r" :user-id "alice" :online? false
                            :display-name "Workstation" :directories (:directories report)}}
                     ((:snapshot again))))
              (is (= :runner_offline
                     (try ((:validate-directory! again) "r" "/workspace")
                          (catch clojure.lang.ExceptionInfo e (:code (ex-data e))))))
              (finally ((:shutdown! restarted)))))
          (finally ((:cancel! link)))))
      (finally ((:shutdown! service))))))

(deftest ownership-validation-and-directory-removal-apply-before-new-bindings
  (let [service (catalogue/catalogue-service (database) (atom {}))
        a ((:for-user service) "alice") b ((:for-user service) "bob")]
    (try
      (is (thrown? clojure.lang.ExceptionInfo ((:for-user service) "")))
      ((:report! a) "r" report)
      (is (= {} ((:snapshot b))))
      (is (thrown? clojure.lang.ExceptionInfo ((:report! b) "r" report)))
      (is (thrown? clojure.lang.ExceptionInfo (connect! b)))
      (is (thrown? clojure.lang.ExceptionInfo ((:validate-directory! b) "r" "/workspace")))
      (let [link (connect! a)]
        (try
          (let [binding ((:validate-directory! a) "r" "/workspace")]
            ((:report! a) "r" {:directories ["/other"]})
            (is (= {:runner-id "r" :workdir "/workspace"} binding))
            (is (thrown? clojure.lang.ExceptionInfo ((:validate-directory! a) "r" "/workspace")))
            (is (= {:runner-id "r" :workdir "/other"}
                   ((:validate-directory! a) "r" "/other"))))
          (finally ((:cancel! link)))))
      (doseq [bad [{:directories [nil]} {:directories [""]}
                   {:device-name 1 :directories []}]]
        (is (thrown? clojure.lang.ExceptionInfo ((:report! a) "r" bad))))
      (is (= {:display-name "Workstation" :directories ["/other"]}
             (select-keys (get ((:snapshot a)) "r") [:display-name :directories])))
      (finally ((:shutdown! service))))))

(deftest observers-share-deltas-and-reacquire-current-snapshots
  (let [runners (atom {}) service (catalogue/catalogue-service (database) runners)
        host ((:for-user service) "alice") other ((:for-user service) "bob")
        a (observe! host) b (observe! host) isolated (observe! other)]
    (try
      (doseq [reader [a b isolated]]
        (is (= {:kind :snapshot :runners {}} (take! (:values reader)))))
      ((:report! host) "r" report)
      (let [initial (take! (:values a))]
        (is (= initial (take! (:values b))))
        (is (= ((:snapshot host)) (state/ingest {} initial))))
      (let [link (connect! host)]
        (try
          (doseq [reader [a b]]
            (is (= {:kind :delta :runners {"r" {:online? true}}} (take! (:values reader)))))
          (is (thrown? clojure.lang.ExceptionInfo (connect! host)))
          ((:cancel! a))
          ((:report! host) "r" {:device-name "Updated" :directories []})
          (is (= "Updated" (get-in (take! (:values b)) [:runners "r" :display-name])))
          (let [late (observe! host)]
            (try
              (is (= {:kind :snapshot :runners ((:snapshot host))} (take! (:values late))))
              (finally ((:cancel! late)))))
          ((:fail! link) (ex-info "Socket lost" {}))
          (is (= {:kind :delta :runners {"r" {:online? false}}} (take! (:values b))))
          (is (= [] (get-in ((:snapshot host)) ["r" :directories])))
          (finally ((:cancel! link)))))
      (is (nil? (.poll (:values isolated))))
      ((:cancel! b))
      ((:report! host) "r" report)
      (let [again (observe! host)]
        (try
          (is (= {:kind :snapshot :runners ((:snapshot host))} (take! (:values again))))
          (finally ((:cancel! again)))))
      (finally
        (doseq [reader [a b isolated]] ((:cancel! reader)))
        ((:shutdown! service))))))

(deftest slow-first-transfer-and-old-cleanup-preserve-current-connection
  (let [runners (atom {}) service (catalogue/catalogue-service (database) runners)
        host ((:for-user service) "alice") ready (LinkedBlockingQueue.)
        reader ((:signal host) #(.offer ready true) (fn []))]
    (try
      ((:report! host) "r" report)
      ;; The unchanged public server API must also notify catalogue observers.
      (let [old (server/connect! runners "r" (channel/text (fn [_ ok _] (ok)) (fn [])))
            token (:token (registry/lookup runners "r"))]
        (try
          (take! ready)
          (is (= {:kind :snapshot :runners ((:snapshot host))} @reader))
          ((:cancel! old))
          (let [fresh (connect! host)]
            (try
              (registry/unregister! runners "r" token)
              ((:cancel! old))
              (is (some? (registry/lookup runners "r")))
              (take! ready)
              (is (= {:kind :delta :runners {"r" {:online? true}}} @reader))
              (finally ((:cancel! fresh)))))
          (finally ((:cancel! old)))))
      (finally (reader) ((:shutdown! service))))))

(deftest failed-durable-report-does-not-publish-or-replace-last-report
  (let [db (database) service (catalogue/catalogue-service db (atom {}))
        host ((:for-user service) "alice")]
    (try
      ((:report! host) "r" report)
      (let [observer (observe! host)]
        (try
          (take! (:values observer))
          ;; Exercise a real storage failure after report validation succeeds.
          (jdbc/execute! db
            ["CREATE TRIGGER reject_runner_report BEFORE UPDATE ON runner_catalogue
              BEGIN SELECT RAISE(ABORT, 'storage unavailable'); END"])
          (is (thrown? java.sql.SQLException
                ((:report! host) "r" {:device-name "Lost report" :directories []})))
          (is (nil? (.poll (:values observer))))
          (is (= {:display-name "Workstation" :directories (:directories report)}
                 (select-keys (get ((:snapshot host)) "r") [:display-name :directories])))
          (finally ((:cancel! observer)))))
      (finally ((:shutdown! service))))))

(deftest server-supplies-a-display-name-without-a-device-name
  (let [service (catalogue/catalogue-service (database) (atom {}))
        host ((:for-user service) "alice")]
    (try
      (doseq [[id device-name] [["missing" nil] ["blank" "  "]]]
        ((:report! host) id {:device-name device-name :directories []})
        (is (= "Runner" (get-in ((:snapshot host)) [id :display-name]))))
      (finally ((:shutdown! service))))))
