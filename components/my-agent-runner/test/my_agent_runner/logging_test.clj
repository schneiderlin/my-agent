(ns my-agent-runner.logging-test
  (:require [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is run-tests testing]]
            [my-agent-runner.logging :as log]))

(defn- entries [writer]
  (mapv #(json/read-str % :key-fn keyword)
        (remove str/blank? (str/split-lines (str writer)))))

(deftest levels-switch-without-restarting-and-preserve-standard-events
  (let [original (log/level)
        writer (java.io.StringWriter.)]
    (try
      (binding [log/*writer* writer
                log/*now-ms* (constantly 42)]
        (log/set-level! :standard)
        (is (nil? (log/log! :delivery-snapshot {:count 3})))
        (is (thrown? Exception (log/log! :ack-received)))
        (is (true? (log/log! :ack-received {:sequence 17})))
        (is (true? (log/log! :ack-failed {:sequence 18
                                          :exception-class "clojure.lang.ExceptionInfo"})))
        (log/set-level! "detailed")
        (is (true? (log/log! :delivery-snapshot {:count 3}))))
      (is (= [{:timestamp-ms 42 :level "standard" :event "ack-received" :sequence 17}
              {:timestamp-ms 42 :level "standard" :event "ack-failed" :sequence 18
               :exception-class "clojure.lang.ExceptionInfo"}
              {:timestamp-ms 42 :level "detailed" :event "delivery-snapshot" :count 3}]
             (entries writer)))
      (finally
        (log/set-level! original)))))

(deftest schema-rejects-payloads-and-raw-exceptions
  (let [original (log/level)
        writer (java.io.StringWriter.)
        error (ex-info "C:\\private\\payload.txt has secret-token"
                       {:code :storage :token "secret-token"})]
    (try
      (log/set-level! :standard)
      (binding [log/*writer* writer
                log/*now-ms* (constantly 7)]
        (is (thrown? Exception
                     (log/log! :ack-applied {:sequence 1 :payload {:secret true}})))
        (is (thrown? Exception
                     (log/log! :runner-error {:stage "C:\\private\\payload.txt"})))
        (log/log! :runner-error (assoc (log/error-fields error) :stage :storage)))
      (testing "only controlled exception metadata reaches the JSON line"
        (is (= [{:timestamp-ms 7
                 :level "standard"
                 :event "runner-error"
                 :stage "storage"
                 :exception-class "clojure.lang.ExceptionInfo"
                 :code "storage"}]
               (entries writer)))
        (is (not (str/includes? (str writer) "private")))
        (is (not (str/includes? (str writer) "secret-token"))))
      (finally
        (log/set-level! original)))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.logging-test)]
    (shutdown-agents)
    (when (pos? (+ fail error)) (System/exit 1))))
