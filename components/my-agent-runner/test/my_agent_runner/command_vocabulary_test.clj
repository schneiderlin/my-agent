(ns my-agent-runner.command-vocabulary-test
  "The host's command table and the contract's declaration are one vocabulary.

   Two UIs send these names and one host answers them, so the failure this test
   exists for is silent by nature: a button whose name the host does not
   dispatch, or a handler nothing can reach. Neither is a compile error; one is a
   dead click, the other dead code."
  (:require [clojure.test :refer [deftest is run-tests]]
            [com.zihao.my-agent-runner-state.interface :as state]
            [my-agent-runner.desktop :as desktop]))

(deftest declared-commands-and-dispatched-commands-are-the-same-set
  (is (= state/action-keys (set (keys desktop/command-dispatch)))
      "every declared command has a handler, and every handler is declared"))

(deftest a-command-name-crosses-the-bridge-only-when-it-is-declared
  (is (= "update-runner" (state/action-name :update-runner)))
  (is (thrown? Throwable (state/action-name :not-a-command))
      "a UI naming a command it does not have fails at its own call site")
  (is (= :directory-menu (state/action-key "directory-menu")))
  (is (nil? (state/action-key "directory-menue"))
      "a misspelled name reaches the host as an unsupported action, not a handler"))

(deftest payload-keys-the-host-reads-are-declared
  (doseq [[_ {:keys [payload]} :as entry] state/actions]
    (is (set? (or (:required payload) #{}))
        (str "a command declares its required payload keys as a set: " (pr-str entry))))
  (is (= #{:server-url} (get-in state/actions [:save-server-url :payload :required])))
  (is (= #{:runner-id :thread-id}
         (get-in state/actions [:read-router-memory :payload :required]))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.command-vocabulary-test)]
    (shutdown-agents)
    (when (pos? (+ fail error)) (System/exit 1))))
