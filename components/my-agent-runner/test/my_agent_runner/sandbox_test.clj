(ns my-agent-runner.sandbox-test
  (:require [babashka.fs :as fs]
            [clojure.test :refer [deftest is run-tests]]
            [my-agent-runner.inbound :as inbound]
            [my-agent-runner.platform :as platform]
            [my-agent-runner.processes :as processes]
            [my-agent-runner.runtime-test :as fixture]))

(defn- rpc [rt message]
  (let [reply (atom nil)]
    (inbound/dispatch! rt #(reset! reply (:response %)) (assoc message :request-id "request"))
    @reply))

(deftest native-workspace-lifecycle
  (fixture/with-runner
    (fn [root runtime]
      (let [base (str (fs/path root "workspaces"))
            rt (assoc runtime :sandbox-root base)
            a (str (random-uuid)) b (str (random-uuid))
            control (fn [action id] (:state (rpc rt {:op :windows-native :query {:action action :thread id}})))
            request (fn [id n tool args]
                      {:op :execute :key [id n] :request {:session-id id :runner-id "r" :sandbox "windows-native"
                                                         :call {:id (str n) :name tool :args args}}})
            run (fn [id n tool args]
                  (let [message (request id n tool args)]
                    (is (= :running (:state (rpc rt message))))
                    (:result (fixture/completed rt (:key message)))))
            write (request a 1 "write_file" {:path "marker" :content "A"})]
        (is (= :rejected (:state (rpc (dissoc rt :sandbox-root) write))))
        (is (= :rejected (control "destroy" "..")))
        (doseq [id [a b]] (is (= :ok (control "create" id))))
        (is (= :rejected (:state (rpc rt (assoc-in write [:request :workdir] root)))))
        (is (= :running (:state (rpc rt write))))
        (is (= "succeeded" (get-in (fixture/completed rt [a 1]) [:result :kind])))
        (is (= "succeeded" (:kind (run b 2 "write_file" {:path "marker" :content "B"}))))
        (doseq [action ["sleep" "resume"]] (is (= :ok (control action a))))
        (is (= "A" (:output (run a 3 "read_file" {:path "marker"}))))
        (when-not platform/windows?
          (fs/create-sym-link (fs/path base a "other") (fs/path base b)))
        (let [command (if platform/windows? "ping.exe -n 30 127.0.0.1" "sleep 30")
              process (:shell (run a 6 "bash" {:command command :wait_ms 0}))]
          (is (= :running (:status process)))
          (is (= :ok (control "destroy" a)))
          (is (processes/idle? (:processes rt))))
        (is (= :ok (control "destroy" a)))
        (is (not (fs/exists? (fs/path base a))))
        (is (= :completed (:state (rpc rt write))))
        (is (= :rejected (control "resume" a)))
        (is (= :rejected (:state (rpc rt (request a 4 "read_file" {:path "marker"})))))
        (is (= "B" (:output (run b 5 "read_file" {:path "marker"}))))))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.sandbox-test)]
    (System/exit (if (zero? (+ fail error)) 0 1))))
