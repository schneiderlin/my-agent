(ns my-agent-runner.delivery-test
  (:require [babashka.fs :as fs]
            [clojure.test :refer [deftest is run-tests]]
            [my-agent-runner.delivery :as delivery]
            [my-agent-runner.directories :as directories]))

(deftest directory-changes-reconnect-and-send-failure
  (let [root (fs/create-temp-dir {:prefix "runner-dirs-"})
        config (directories/open-config (str (fs/path root "dirs.edn")))
        sent (atom []) transport {:send-directories! #(swap! sent conj %)}]
    (try
      (let [before (delivery/advertise! config transport nil)]
        (delivery/advertise! config transport before)
        (is (= [[]] @sent))
        (directories/add! config (str root))
        (is (thrown? Exception (delivery/advertise! config {:send-directories! #(throw (ex-info "Offline" {:paths %}))} before)))
        (let [after (delivery/advertise! config transport before)]
          (is (= [[] [(str root)]] @sent))
          (delivery/advertise! config (assoc transport :connection 2) after)
          (is (= 3 (count @sent)))
          (is (nil? (delivery/advertise! config nil after)))))
      (finally (fs/delete-tree root)))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.delivery-test)]
    (shutdown-agents) (when (pos? (+ fail error)) (System/exit 1))))
