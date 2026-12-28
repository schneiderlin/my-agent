(ns com.zihao.agent-runner-execution.execution-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is use-fixtures]]
            [missionary.core :as m]
            [com.zihao.agent-runner-execution.interface :as execution]
            [com.zihao.agent-runner-wire.interface :as result])
  (:import [java.nio.file Files]
           [java.util.concurrent LinkedBlockingQueue TimeUnit]))

(def ^:dynamic *path* nil)
(use-fixtures :each
  (fn [test!]
    (let [dir (.toFile (Files/createTempDirectory "execution-v2-" (make-array java.nio.file.attribute.FileAttribute 0)))]
      (try (binding [*path* (.getPath (io/file dir "ledger.sqlite"))] (test!))
           (finally (doseq [file (reverse (file-seq dir))] (io/delete-file file)))))))

(def request {:session-id "s" :runner-id "r" :workdir "/workspace"
              :call {:id "tool" :name "read_file" :args {"path" "a"}}})
(def payload {:kind "succeeded" :output "text" :diff {:old "a" :new "b"}
              :image {:name "x.png" :media_type "image/png" :data_base64 "AQID"}
              :shell {:id "process" :status "completed" :exit-code 0 :offset 4}})
(defn- execute [key] {:op :execute :key key :request request})
(defn- probe []
  (let [calls (LinkedBlockingQueue.)]
    {:calls calls :tool-task (fn [request]
                              (m/sp (let [finish (m/dfv)]
                                      (.add calls {:request request :finish! finish})
                                      (let [value (m/? finish)]
                                        (if (instance? Throwable value) (throw value) value)))))}))
(defn- take-call! [^LinkedBlockingQueue calls]
  (or (.poll calls 2 TimeUnit/SECONDS) (throw (ex-info "No task progress" {}))))
(defn- completed! [handle! key]
  (let [deadline (+ (System/nanoTime) 2000000000)]
    (loop []
      (let [response (handle! {:op :poll :key key})]
        (cond (= :completed (:state response)) response
              (> (System/nanoTime) deadline) (throw (ex-info "No completion" {}))
              :else (do (Thread/yield) (recur)))))))

(deftest concurrent-duplicates-conflicts-and-independent-workers
  (let [{:keys [calls tool-task]} (probe) {:keys [handle! shutdown!]} (execution/service *path* tool-task)
        gate (promise) workers (doall (repeatedly 16 #(future @gate (handle! (execute [1])))))]
    (try
      (is (= {:state :missing} (handle! {:op :poll :key [1]})))
      (is (= {:state :missing} (handle! {:op :ack :key [2]})))
      (deliver gate true)
      (doseq [worker workers] (is (= {:state :running} @worker)))
      (let [one (take-call! calls)]
        (is (nil? (.poll calls)))
        (is (= {:state :running} (handle! {:op :ack :key [1]})))
        (is (thrown? Exception (handle! (assoc-in (execute [1]) [:request :workdir] "/other"))))
        (handle! (execute [2]))
        ((:finish! (take-call! calls)) payload)
        (is (= {:state :completed :result payload} (completed! handle! [2])))
        (is (= {:state :running} (handle! {:op :poll :key [1]})))
        ((:finish! one) payload)
        (is (= {:state :completed :result payload} (completed! handle! [1])))
        (is (= {:state :completed :result payload} (handle! (assoc (execute [1]) :request-id "new")))))
      (finally (shutdown!)))))

(deftest restart-retains-full-result-ack-identity-and-interrupted-work
  (let [{:keys [calls tool-task]} (probe) first (execution/service *path* tool-task)]
    (try
      ((:handle! first) (execute [1]))
      ((:finish! (take-call! calls)) payload)
      (completed! (:handle! first) [1])
      ((:handle! first) (execute [2])) (take-call! calls)
      (finally ((:shutdown! first))))
    (let [{:keys [handle! shutdown!]} (execution/service *path* tool-task)]
      (try
        (is (= {:state :completed :result payload} (handle! (execute [1]))))
        (is (= "execution_interrupted" (get-in (handle! (execute [2])) [:result :code])))
        (is (= {:state :delivered} (handle! {:op :ack :key [1]})))
        (is (= {:state :delivered} (handle! {:op :ack :key [1]})))
        (finally (shutdown!))))
    (let [{:keys [handle! shutdown!]} (execution/service *path* tool-task)]
      (try
        (is (= {:state :delivered} (handle! (execute [1]))))
        (is (thrown? Exception (handle! (assoc-in (execute [1]) [:request :runner-id] "other"))))
        (is (nil? (.poll calls)))
        (finally (shutdown!))))))

(deftest immediate-results-factory-errors-and-invalid-results
  (let [{:keys [handle! shutdown!]}
        (execution/service *path* (fn [request]
                                   (case (get-in request [:call :name])
                                     "factory" (throw (ex-info "Cannot construct" {:code :factory_failed}))
                                     "invalid" (m/sp "obsolete output string")
                                     (m/sp payload))))]
    (try
      (doseq [[id tool expected] [[1 "read_file" payload]
                                [2 "factory" (result/failure :factory_failed "Cannot construct")]
                                [3 "invalid" (result/failure :invalid_tool_result "Invalid structured Runner result")]]]
        (handle! (assoc-in (execute [id]) [:request :call :name] tool))
        (is (= expected (:result (completed! handle! [id])))))
      (is (thrown? Exception (handle! {:op :poll :key "bad"})))
      (is (thrown? Exception (handle! {:op :unknown :key [1]})))
      (shutdown!) (shutdown!)
      (is (thrown? Exception (handle! (execute [4]))))
      (finally (shutdown!)))))
