(ns my-agent-runner.tool-env-integration-test
  "Real POSIX process boundaries with fixture tools, never host tool versions."
  (:require [babashka.fs :as fs]
            [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is run-tests]]
            [my-agent-runner.locks :as locks]
            [my-agent-runner.processes :as processes]
            [my-agent-runner.runtime :as runtime]))

(defn- with-dir [f]
  (let [root (fs/create-temp-dir {:prefix "runner-tool-env-process-"})]
    (try (f (str root)) (finally (fs/delete-tree root)))))

(defn- executable! [path body]
  (fs/create-dirs (fs/parent path))
  (spit (str path) (str "#!/bin/sh\n" body "\n"))
  (fs/set-posix-file-permissions path "rwx------")
  (str path))

(defn- fixture-env [root]
  (let [home (str (fs/create-dirs (fs/path root "home")))
        tools (str (fs/create-dirs (fs/path root "tools")))
        mise-bin (str (fs/path home ".local/bin/mise"))
        ;; Keep real host mise off PATH: these cases exercise fixture/home
        ;; discovery, not the invoking developer's configured executable.
        env-json (json/write-str {"PATH" (str tools ":/usr/bin:/bin")
                                  "PROJECT_VALUE" "from-mise" "OVERRIDE" "from-mise"})]
    (executable! (fs/path tools "exit-marker") "printf 'child:%s/%s' \"$PROJECT_VALUE\" \"$OVERRIDE\"")
    (executable! mise-bin
                 (str "printf '%s' '" env-json "'\n"
                      "printf '%s' \"$MISE_AUTO_INSTALL/$MISE_NOT_FOUND_AUTO_INSTALL\" >'"
                      (fs/path root "no-install") "'"))
    {"HOME" home
     "PATH" "/usr/bin:/bin"
     "MISE_BIN" mise-bin}))

(deftest shell-and-descendants-receive-workdir-tool-environment
  (with-dir
    (fn [root]
      (let [workdir (str (fs/create-dirs (fs/path root "project/nested")))
            inherited (fixture-env root)
            rt (processes/registry {:tool-env-options {:env inherited :shell-env? false}})]
        (try
          (let [result (processes/start! rt {:command "printf '%s/%s/%s/' \"$PROJECT_VALUE\" \"$OVERRIDE\" \"$MISE_NOT_FOUND_AUTO_INSTALL\"; /bin/sh -c 'exit-marker'"
                                             :workdir workdir :thread-id "owner"
                                             :env {"OVERRIDE" "from-call"} :wait-ms 3000})]
            (is (= :completed (:status result)))
            (is (= "from-mise/from-call//child:from-mise/from-call" (:output result)))
            (is (= "0/0" (slurp (str (fs/path root "no-install"))))))
          (finally (processes/shutdown! rt)))))))

(deftest home-fallback-exposes-mise-and-preserves-inherited-environment
  (with-dir
    (fn [root]
      (let [env (fixture-env root)
            inherited (dissoc env "MISE_BIN")
            rt (processes/registry {:tool-env-options {:env inherited :shell-env? false}})]
        (try
          (let [result (processes/start! rt {:command "printf '%s/%s/%s' \"$PROJECT_VALUE\" \"$(command -v mise)\" \"$(command -v exit-marker)\""
                                             :workdir root :thread-id "owner" :wait-ms 3000})]
            (is (= :completed (:status result)))
            (is (= (str "from-mise/" (get env "MISE_BIN") "/" (fs/path root "tools/exit-marker"))
                   (:output result))))
          (finally (processes/shutdown! rt)))))))

(deftest no-mise-keeps-inherited-environment-and-bash-is-not-login
  (with-dir
    (fn [root]
      (let [inherited {"HOME" (str (fs/create-dirs (fs/path root "empty-home")))
                       "PATH" "/usr/bin:/bin" "INHERITED" "present"}
            rt (processes/registry {:tool-env-options {:env inherited :shell-env? false}})]
        (spit (str (fs/path (get inherited "HOME") ".bash_profile"))
              "export LOGIN_PROFILE_VALUE=loaded\n")
        (try
          (let [result (processes/start! rt {:command "printf '%s/%s/%s' \"$INHERITED\" \"${LOGIN_PROFILE_VALUE-unset}\" \"$0\""
                                             :workdir root :thread-id "owner" :wait-ms 3000})]
            (is (= :completed (:status result)))
            (is (str/includes? (:output result) "present/unset/"))
            (is (not (str/starts-with? (:output result) "-"))))
          (finally (processes/shutdown! rt)))))))

(deftest resolver-failure-and-timeout-never-start-requested-command
  (with-dir
    (fn [root]
      (let [marker (fs/path root "executed")
            request {:command (str "printf ran >'" marker "'") :workdir root
                     :thread-id "owner" :wait-ms 0}
            base-env (fixture-env root)]
        (doseq [[mise-body timeout expected-code]
                [["printf '{\"SECRET\":\"do-not-return\"}'\nprintf 'secret diagnostic' >&2\nexit 9" 1000 :mise-exit]
                 ["sleep 30" 100 :mise-timeout]]]
          (executable! (get base-env "MISE_BIN") mise-body)
          (let [rt (processes/registry {:tool-env-options {:env base-env :timeout-ms timeout :shell-env? false}})
                error (try (processes/start! rt request)
                           (catch Exception e e))]
            (try
              (is (= expected-code (:code (ex-data error))))
              (is (not (fs/exists? marker)))
              (is (not (str/includes? (str error) "secret")))
              (finally (processes/shutdown! rt)))))))))

(deftest runtime-converts-resolution-failure-without-executing-command
  (with-dir
    (fn [root]
      (let [process-lock (locks/acquire! (str (fs/path root "runner.lock")) false)
            rt (try
                 (runtime/start! {:data-dir (str (fs/path root "data")) :runner-id "tool-env"
                                  :interval-ms 20 :process-lock process-lock
                                  :process-config {:tool-env-options
                                                   {:env {"MISE_BIN" (str (fs/path root "missing"))}}}})
                 (catch Throwable error (locks/release! process-lock) (throw error)))
            marker (fs/path root "executed")]
        (try
          (runtime/handle! rt {:op :execute :key ["owner" "turn" 0 "shell"]
                               :request {:session-id "owner" :turn-id "turn" :workdir root
                                         :call {:id "shell" :name "bash" :args {:command (str "printf ran >'" marker "'")}}}})
          (let [deadline (+ (System/nanoTime) 5000000000)]
            (loop []
              (when (and (empty? (runtime/pending-results rt)) (< (System/nanoTime) deadline))
                (Thread/sleep 10) (recur))))
          (let [result (:result (first (runtime/pending-results rt)))]
            (is (= "failed" (:kind result)))
            (is (false? (:retryable result)))
            (is (not (fs/exists? marker))))
          (finally (runtime/stop! rt)))))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.tool-env-integration-test)]
    (shutdown-agents)
    (when (pos? (+ fail error)) (System/exit 1))))
