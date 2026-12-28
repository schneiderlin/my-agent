(ns my-agent-runner.platform-test
  (:require [clojure.test :refer [deftest is run-tests]]
            [my-agent-runner.platform :as platform]))

(deftest windows-home-is-the-os-profile-not-home-or-jolt-user-home
  (doseq [env [{"USERPROFILE" "C:\\Users\\person"}
               {"USERPROFILE" "C:\\Users\\person" "HOME" "D:\\other"}]
          jvm-home ["" "D:\\wrong"]]
    (is (= "C:\\Users\\person" (platform/home-dir true env jvm-home))))
  (is (thrown? Exception (platform/home-dir true {} "D:\\wrong")))
  (is (thrown? Exception (platform/home-dir true {"USERPROFILE" ""} "D:\\wrong"))))

(deftest non-windows-home-keeps-the-system-property
  (is (= "/home/person" (platform/home-dir false {"USERPROFILE" "ignored" "HOME" "ignored"} "/home/person"))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.platform-test)]
    (shutdown-agents)
    (when (pos? (+ fail error)) (System/exit 1))))
