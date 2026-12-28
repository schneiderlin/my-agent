(ns my-agent-runner.schema-test
  "The schemas are documentation, so nothing at runtime complains when a map
   drifts away from its name. This is what complains: every producer's real key
   set is compared with the schema that names it."
  (:require [babashka.fs :as fs]
            [clojure.set :as set]
            [clojure.test :refer [deftest is run-tests testing]]
            [malli.core :as m]
            [my-agent-runner.processes :as processes]
            [my-agent-runner.schema :as schema]
            [my-agent-runner.tools.execution :as execution]))

(defn- with-command [f]
  (let [dir (fs/create-temp-dir {:prefix "runner-schema-"})
        rt (processes/registry {})]
    (try
      (f rt (str dir))
      (finally (processes/shutdown! rt) (fs/delete-tree dir)))))

(defn- run-once [rt workdir]
  (processes/start! rt {:command "echo hi" :workdir workdir
                        :thread-id "schema-test" :wait-ms 5000}))

(deftest a-real-process-snapshot-has-exactly-the-schema-keys
  (with-command
    (fn [rt workdir]
      (is (= (schema/keys-of schema/process-snapshot)
             (set (keys (run-once rt workdir))))))))

(deftest the-kernel-view-is-a-projection-of-the-snapshot
  (is (every? (schema/keys-of schema/process-snapshot)
              (schema/keys-of schema/process-status-view)))
  (with-command
    (fn [rt workdir]
      (let [snapshot (run-once rt workdir)]
        (is (= (schema/keys-of schema/process-status-view)
               (set (keys (select-keys snapshot execution/status-view-keys)))))))))

(deftest the-registry-policy-matches-its-schema
  (let [registry (processes/registry)]
    (is (= (schema/keys-of schema/process-limits) (set (keys (:limits registry)))))
    (is (= (schema/keys-of schema/tool-config) (set (keys (:tools registry)))))
    (testing "limits and tool wiring stay separate concerns"
      (is (empty? (set/intersection (schema/keys-of schema/process-limits)
                                            (schema/keys-of schema/tool-config)))))))

(deftest a-flat-config-becomes-the-split-shape
  (let [registry (processes/registry {:running-buffer-bytes 16 :shell-family "cmd"})]
    (is (= 16 (get-in registry [:limits :running-buffer-bytes])))
    (is (= "cmd" (get-in registry [:tools :shell-family])))
    (testing "defaults survive normalization"
      (is (= 256 (get-in registry [:limits :finished-limit]))))))

(deftest a-tool-result-names-the-snapshot-it-speaks-about
  (with-command
    (fn [rt workdir]
      (let [snapshot (run-once rt workdir)
            result (execution/result snapshot)
            allowed (schema/keys-of schema/tool-result)]
        (is (every? allowed (keys result)))
        (is (= (schema/keys-of schema/process-snapshot)
               (set (keys (:shell result)))))
        (testing "the schema links the two concepts instead of restating the fields"
          (let [shell-schema (some (fn [[key child]] (when (= key :shell) child))
                                   (m/entries (m/deref schema/tool-result)))]
            (is (= (schema/keys-of schema/process-snapshot)
                   (schema/keys-of shell-schema)))))))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.schema-test)]
    (shutdown-agents)
    (when (pos? (+ fail error)) (System/exit 1))))
