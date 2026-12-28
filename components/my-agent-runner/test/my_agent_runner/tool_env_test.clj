(ns my-agent-runner.tool-env-test
  (:require [babashka.fs :as fs]
            [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is run-tests testing]]
            [my-agent-runner.tool-env :as tool-env]))

(defn- with-dir [f]
  (let [root (fs/create-temp-dir {:prefix "runner-tool-env-"})]
    (try (f (str root)) (finally (fs/delete-tree root)))))

(defn- executable! [path]
  (fs/create-dirs (fs/parent path))
  (spit (str path) "#!/bin/sh\nexit 0\n")
  (when-not (str/starts-with? (str/lower-case (System/getProperty "os.name")) "windows")
    (fs/set-posix-file-permissions path "rwx------"))
  (str path))

(deftest merge-precedence-and-windows-case-folding
  (is (= {"PATH" "resolved" "TOKEN" "call" "INHERITED" "yes"}
         (tool-env/merge-env false
                             {"PATH" "old" "TOKEN" "inherited" "INHERITED" "yes"}
                             {"PATH" "resolved" "TOKEN" "resolved"}
                             {"TOKEN" "call"})))
  (is (= {"PATH" "call" "SYSTEMROOT" "system" "项目" "空格"}
         (tool-env/merge-env true
                             {"Path" "old" "SystemRoot" "system" "项目" "旧"}
                             {"PATH" "resolved" "项目" "空格"}
                             {"path" "call"})))
  (is (= ["PATH" "SYSTEMROOT" "项目"]
         (keys (tool-env/merge-env true {"path" "1" "SystemRoot" "2" "项目" "3"})))))

(deftest discovery-policy
  (is (= {:strategy :inherited}
         (tool-env/discovery-plan {:env {} :windows? false :shell-env? false})))
  (is (= {:strategy :mise :source :path :mise-bin "/tools/mise"}
         (tool-env/discovery-plan {:env {"PATH" "/tools"} :path-mise "/tools/mise"})))
  (is (= {:strategy :mise :source :explicit :mise-bin "/chosen/mise"}
         (tool-env/discovery-plan {:env {"MISE_BIN" "/chosen/mise"} :path-mise "/other/mise"})))
  (is (= :inherited
         (:strategy (tool-env/discovery-plan {:env {"HOME" "/home/u"} :windows? true}))))
  (with-dir
    (fn [root]
      (is (= {:strategy :mise :source :home
              :mise-bin (str (fs/path root ".local/bin/mise"))}
             (tool-env/discovery-plan {:env {"HOME" root} :windows? false :shell-env? false}))))))

(deftest resolution-merges-workdir-values-without-duplicating-path
  (with-dir
    (fn [root]
      (let [mise (executable! (fs/path root "bin/mise"))
            calls (atom [])
            options {:env {"PATH" "/old/bin" "KEEP" "inherited" "VALUE" "old"}
                     :which (fn [_ _] nil)
                     :executable? (constantly true)
                     :windows? false :shell-env? false
                     :run-mise! (fn [bin workdir env timeout]
                                  (swap! calls conj [bin workdir env timeout])
                                  (json/write-str {"PATH" "/tool/bin" "VALUE" "mise" "NEW" "yes"}))}]
        (is (= {"PATH" "call/bin" "KEEP" "inherited" "VALUE" "call" "NEW" "yes"
                "MISE_BIN" mise}
               (tool-env/resolve-env root {"VALUE" "call" "PATH" "call/bin"}
                                     (assoc options :env (assoc (:env options) "MISE_BIN" mise)))))
        (is (= [[mise root {"PATH" "/old/bin" "KEEP" "inherited" "VALUE" "old"
                            "MISE_BIN" mise} 10000]] @calls))))))

(deftest bundled-tools-prefix-inherited-path-only
  (let [base {:windows? true :path-prefix "C:\\Runner\\bin"
              :env {"Path" "C:\\host" "SystemRoot" "C:\\Windows"}
              :which (fn [_ _] nil)}
        resolved (tool-env/resolve-env "C:\\work" {"CUSTOM" "call"} base)]
    (is (= "C:\\Runner\\bin;C:\\host" (get resolved "PATH")))
    (is (= "C:\\Windows" (get resolved "SYSTEMROOT")))
    (is (= "call" (get resolved "CUSTOM"))))
  (let [resolved (tool-env/resolve-env
                  "C:\\work" {}
                  {:windows? true :path-prefix "C:\\Runner\\bin"
                   :env {"PATH" "C:\\host" "MISE_BIN" "C:\\mise.exe"}
                   :which (fn [_ _] nil)
                   :executable? (constantly true)
                   :run-mise! (fn [bin _ env _]
                                (is (= "C:\\Runner\\bin;C:\\host" (get env "PATH")))
                                (json/write-str {"PATH" "C:\\mise\\tools"}))})]
    (is (= "C:\\mise\\tools" (get resolved "PATH")))))

(deftest per-call-explicit-mise-is-authoritative
  (with-dir
    (fn [root]
      (let [mise (executable! (fs/path root "call-mise"))]
        (is (= "yes"
               (get (tool-env/resolve-env root {"MISE_BIN" mise}
                                          {:env {"PATH" "/bin" "MISE_BIN" "/invalid/host"}
                                           :which (fn [_ _] nil)
                                           :shell-env? false
                                           :run-mise! (fn [bin _ _ _]
                                                        (assert (= mise bin))
                                                        (json/write-str {"EXPLICIT" "yes"}))})
                    "EXPLICIT")))))))

(deftest inherited-path-discovery-and-home-fallback
  (with-dir
    (fn [root]
      (let [home (str (fs/create-dirs (fs/path root "home")))
            mise (executable! (fs/path home ".local/bin/mise"))
            resolve (fn [env overrides]
                      (tool-env/resolve-env root overrides
                                            {:env env :which fs/which :windows? false :shell-env? false
                                             :executable? (constantly true)
                                             :run-mise! (fn [_ _ _ _]
                                                          (json/write-str {"PATH" "/mise/tools" "PROJECT" "yes"}))}))]
        (testing "a per-call PATH cannot silently select a different executable"
          (let [other (executable! (fs/path root "other/mise"))
                result (resolve {"HOME" home "PATH" "/bin"} {"PATH" (str (fs/parent other))})]
            (is (= (str (fs/parent other)) (get result "PATH")))
            (is (= "yes" (get result "PROJECT")))))
        (testing "home fallback appends only its own mise directory"
          (let [result (resolve {"HOME" home "PATH" "/bin"} {})]
            (is (= (str "/mise/tools" fs/path-separator (fs/parent mise)) (get result "PATH")))))
        (testing "mise-provided PATH already containing fallback is unchanged"
          (let [result (tool-env/resolve-env root {} {:env {"HOME" home "PATH" "/bin"}
                                                     :which fs/which :windows? false :shell-env? false
                                                     :executable? (constantly true)
                                                     :run-mise! (fn [_ _ _ _]
                                                                  (json/write-str {"PATH" (str (fs/parent mise))}))})]
            (is (= (str (fs/parent mise)) (get result "PATH")))))))))

(deftest absent-and-invalid-executables-have-different-policies
  (with-dir
    (fn [root]
      (let [base {:env {"HOME" root "PATH" "/bin"} :which (fn [_ _] nil)
                  :executable? (constantly false)
                  :run-mise! (fn [& _] (throw (Exception. "must not run")))}]
        (is (= {"HOME" root "PATH" "/bin"} (tool-env/resolve-env root {} base)))
        (let [error (try (tool-env/resolve-env root {} (assoc-in base [:env "MISE_BIN"]
                                                                   (str (fs/path root "missing"))))
                         (catch Exception e e))]
          (is (= :invalid-mise-bin (:code (ex-data error))))
          (is (not (str/includes? (ex-message error) "missing"))))))))

(deftest nonzero-and-malformed-resolver-results-fail-closed
  (with-dir
    (fn [root]
      (let [mise (executable! (fs/path root "mise"))]
        (doseq [[result code] [[::nonzero :mise-exit]
                               ["{broken" :mise-json]
                               ["null" :mise-json]]]
          (let [error (try (tool-env/resolve-env root {}
                                                 {:env {"MISE_BIN" mise}
                                                  :which (fn [_ _] nil)
                                                  :shell-env? false
                                                  :run-mise! (fn [& _]
                                                               (if (= ::nonzero result)
                                                                 (throw (ex-info "failed" {:code :mise-exit}))
                                                                 result))})
                           (catch Exception e e))]
            (is (= code (:code (ex-data error))))))))))

(deftest failures-and-json-do-not-disclose-environment-values
  (doseq [output ["" "null" "[]" "{broken" "{\"TOKEN\":null}" "{\"TOKEN\":1}"]]
    (let [error (try (tool-env/parse-env output "/work")
                     (catch Exception e e))]
      (is (= :mise-json (:code (ex-data error))) output)
      (is (not (str/includes? (pr-str (ex-data error)) "TOKEN")))))
  (with-dir
    (fn [root]
      (let [mise (executable! (fs/path root "mise"))
            error (try (tool-env/resolve-env root {}
                                             {:env {"MISE_BIN" mise "SECRET" "do-not-disclose"}
                                              :which (fn [_ _] nil)
                                              :shell-env? false
                                              :run-mise! (fn [& _]
                                                           (throw (ex-info "resolver failed" {:category :test})))})
                       (catch Exception e e))]
        (is (= {:category :test} (ex-data error)))
        (is (not (str/includes? (str error) "do-not-disclose")))))))

(deftest shell-environment-wins-over-mise-and-is-cached
  (with-dir
    (fn [root]
      (let [shell-calls (atom 0)
            mise-calls (atom 0)
            options {:env {"PATH" "/inherited/bin" "KEEP" "inherited"}
                     :windows? false
                     :shell-bin "/bin/zsh"
                     :cache (atom {})
                     :stamp (fn [_] :stamp-1)
                     :executable? (constantly true)
                     :which (fn [_ _] nil)
                     :run-shell! (fn [_shell _workdir _env _timeout]
                                   (swap! shell-calls inc)
                                   {"PATH" "/from-shell/bin" "SHELL_VAR" "yes"})
                     :run-mise! (fn [& _]
                                  (swap! mise-calls inc)
                                  (throw (ex-info "mise must not run" {})))}]
        (is (= {"PATH" "/from-shell/bin" "KEEP" "inherited" "SHELL_VAR" "yes"}
               (tool-env/resolve-env root {} options)))
        (is (= 1 @shell-calls))
        (is (zero? @mise-calls))
        (is (= {"PATH" "/from-shell/bin" "KEEP" "inherited" "SHELL_VAR" "yes"}
               (tool-env/resolve-env root {} options))
            "same stamp: cached")
        (is (= 1 @shell-calls) "cached environment must not re-run the shell")
        (tool-env/resolve-env root {} (assoc options :stamp (fn [_] :stamp-2)))
        (is (= 2 @shell-calls) "a changed stamp must re-ask the shell")))))

(deftest shell-failure-falls-back-to-mise
  (with-dir
    (fn [root]
      (let [mise (executable! (fs/path root "mise"))
            options {:env {"MISE_BIN" mise "PATH" "/inherited/bin"}
                     :windows? false
                     :shell-bin "/bin/zsh"
                     :cache (atom {})
                     :stamp (fn [_] :stamp)
                     :executable? (constantly true)
                     :which (fn [_ _] nil)
                     :run-shell! (fn [& _] (throw (ex-info "shell exploded" {:code :nope})))
                     :run-mise! (fn [_ _ _ _] (json/write-str {"PATH" "/from-mise/bin"}))}
            resolved (tool-env/resolve-env root {} options)]
        (is (= "/from-mise/bin" (get resolved "PATH")))))))

(deftest unresolved-shell-is-not-cached
  (with-dir
    (fn [root]
      (let [shell-calls (atom 0)
            options {:env {"PATH" "/inherited/bin"}
                     :windows? false
                     :shell-bin "/bin/zsh"
                     :cache (atom {})
                     :stamp (fn [_] :stamp)
                     :executable? (constantly true)
                     :which (fn [_ _] nil)
                     :run-shell! (fn [& _]
                                   (swap! shell-calls inc)
                                   (throw (ex-info "not yet" {})))
                     :run-mise! (fn [& _] (throw (ex-info "no mise" {})))}]
        (is (= {"PATH" "/inherited/bin"} (tool-env/resolve-env root {} options)))
        (is (= {"PATH" "/inherited/bin"} (tool-env/resolve-env root {} options)))
        (is (= 2 @shell-calls) "a failed resolution must be retried next time")))))

(deftest config-stamp-tracks-project-and-shell-inputs
  (with-dir
    (fn [root]
      (let [before (tool-env/config-stamp root)]
        (is (seq before))
        (is (every? vector? before))
        (spit (str (fs/path root "mise.toml")) "{:tools {}}")
        (is (not= before (tool-env/config-stamp root))
            "adding a project tool file must invalidate the cached environment")))))

(defn -main [& _]
  (let [{:keys [fail error]} (run-tests 'my-agent-runner.tool-env-test)]
    (shutdown-agents)
    (when (pos? (+ fail error)) (System/exit 1))))
