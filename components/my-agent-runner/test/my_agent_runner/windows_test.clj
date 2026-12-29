(ns my-agent-runner.windows-test
  "Explicit Windows integration suite; no Bash, WSL, Python, or Server needed."
  (:require [babashka.fs :as fs]
            [db.sqlite :as sqlite]
            [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is run-tests testing]]
            [jolt.process :as process]
            [my-agent-runner.cli :as cli]
            [my-agent-runner.credentials :as credentials]
            [my-agent-runner.execution-records :as records]
            [my-agent-runner.files :as files]
            [my-agent-runner.local-capabilities-test :as local]
            [my-agent-runner.locks :as locks]
            [my-agent-runner.platform :as platform]
            [my-agent-runner.processes :as processes]
            [my-agent-runner.runtime :as runtime]
            [my-agent-runner.shell :as shell]
            [my-agent-runner.tool-env :as tool-env]
            [my-agent-runner.tools.execution :as tool-execution]
            [my-agent-runner.windows :as windows]))

(defn- with-root [f]
  (let [root (fs/create-temp-dir {:prefix "runner 空格-"})]
    (try (f (str root)) (finally (fs/delete-tree root)))))

(defn- with-processes [config f]
  (let [rt (processes/registry config)]
    (try (f rt) (finally (processes/shutdown! rt)))))

(defn- start [rt root command]
  (processes/start! rt {:command command :workdir root :thread-id "owner" :wait-ms 3000}))

(deftest managed-executable-reads-stdin-through-eof
  (with-root
    (fn [root]
      (with-processes {}
        (fn [rt]
          (let [receipt (processes/start! rt
                          {:executable (str (fs/path (System/getenv "SystemRoot") "System32" "sort.exe"))
                           :input "zeta\r\nalpha\r\n" :workdir root :thread-id "owner" :wait-ms 3000})]
            (is (= [:completed 0 ["alpha" "zeta"]]
                   [(:status receipt) (:exit-code receipt) (str/split-lines (:output receipt))]))))))))

(defn- until [f]
  (let [deadline (+ (System/nanoTime) 5000000000)]
    (loop []
      (if-let [result (f)] result
        (if (> (System/nanoTime) deadline) (throw (ex-info "Windows test timed out" {}))
          (do (Thread/sleep 10) (recur)))))))

(deftest update-launch-requires-a-live-helper-and-commits-only-after-ready
  (with-root
    (fn [root]
      (let [ps (str (fs/path (System/getenv "SystemRoot") "System32/WindowsPowerShell/v1.0/powershell.exe"))
            script (str (fs/path root "helper.ps1"))
            receipt (str (fs/path root "committed"))
            ;; The detached helper can still hold its cwd after sending the receipt.
            launch #(windows/start-update-helper! ps script root receipt (str (fs/parent root)))]
        (spit script "exit 1")
        (is (= :handoff-failed (try (launch) nil (catch Exception e (:code (ex-data e))))))
        (spit script (str "param($RunnerPid,$InstallDirectory,$Payload,$Handoff)\n"
                          "$name = \"Local\\MyAgent-$Handoff\"\n"
                          "$commit = [Threading.EventWaitHandle]::new($false,'ManualReset',\"$name-commit\")\n"
                          "[Threading.EventWaitHandle]::OpenExisting(\"$name-ready\").Set()\n"
                          "if ($commit.WaitOne(5000)) { [IO.File]::WriteAllText($Payload+'.tmp','ok'); "
                          "[IO.File]::Move($Payload+'.tmp',$Payload) }"))
        (launch)
        (is (= "ok" (until #(when (fs/exists? receipt) (not-empty (slurp receipt))))))))))

(defn- with-mise-fixture [root f]
  (let [home (str (fs/create-dirs (fs/path root "home")))
        tools (str (fs/create-dirs (fs/path root "工具 tools")))
        bin (str (fs/path root "fixture mise.cmd"))
        marker (str (fs/path root "executed"))]
    (files/write-file! root "工具 tools/marker.cmd"
                       "@echo off\r\n@echo child:%PROJECT_VALUE%:%OVERRIDE%\r\n")
    (files/write-file! root "fixture mise.cmd"
                       (str "@echo off\r\n"
                            "if not \"%MISE_AUTO_INSTALL%\"==\"0\" exit /b 8\r\n"
                            "if not \"%MISE_NOT_FOUND_AUTO_INSTALL%\"==\"0\" exit /b 8\r\n"
                            "echo " (json/write-str {"Path" (str (str/replace tools "\\" "/")
                                                                  ";" (str/replace (str (fs/path (System/getenv "SystemRoot") "System32")) "\\" "/"))
                                                     "PROJECT_VALUE" "项目 空格"
                                                     "OVERRIDE" "mise"}
                                                    :escape-unicode true :escape-slash false)
                            "\r\n"))
    (f {:home home :tools tools :mise-bin bin :marker marker})))

(deftest windows-path-merging-uses-semicolon-and-preserves-system-values
  (let [merged (tool-env/merge-env true {"Path" "C:\\old" "SystemRoot" "C:\\Windows"}
                                   {"PATH" "D:\\工具 空格;C:\\tools"}
                                   {"path" "E:\\call"})]
    (is (= {"PATH" "E:\\call" "SYSTEMROOT" "C:\\Windows"} merged))
    (is (= "E:\\call" (get merged "PATH")))))

(deftest mise-environment-in-windows-shells-and-descendants
  (with-root
    (fn [root]
      (with-mise-fixture root
        (fn [{:keys [mise-bin marker]}]
          (doseq [family ["powershell" "cmd" "pwsh"]
                  :when (or (not= family "pwsh") (fs/which "pwsh.exe"))]
            (testing family
              (with-processes {:shell-family family
                               :tool-env-options {:env {"PATH" (str (fs/path (System/getenv "SystemRoot") "System32"))
                                                        "SystemRoot" (System/getenv "SystemRoot")
                                                        "ComSpec" (str (fs/path (System/getenv "SystemRoot") "System32/cmd.exe"))
                                                        "PATHEXT" (System/getenv "PATHEXT")
                                                        "MISE_BIN" mise-bin}}}
                (fn [rt]
                  (let [ps? (not= family "cmd")
                        command (if ps?
                                  "[Console]::Write($env:PROJECT_VALUE + '/' + $env:OVERRIDE + '/' + $env:SystemRoot.Length + '/'); cmd.exe /d /c call '工具 tools\\marker.cmd'; exit 0"
                                  "echo %PROJECT_VALUE%/%OVERRIDE%/ & call \"工具 tools\\marker.cmd\" & exit /b 0")
                        result (processes/start! rt {:command command :workdir root :thread-id "owner"
                                                     :env {"override" "call"} :wait-ms 3000})]
                    (is (= :completed (:status result)) result)
                    (is (str/includes? (:output result) "项目 空格/call/") (:output result))
                    (is (str/includes? (:output result) "child:项目 空格:call") (:output result)))))))
          (with-processes {:shell-family "powershell"
                           :tool-env-options {:env (assoc (into {} (System/getenv)) "MISE_BIN" (str root "missing"))}}
            (fn [rt]
              (is (thrown? Exception
                           (processes/start! rt {:command (str "[IO.File]::WriteAllText('" marker "','bad')")
                                                 :workdir root :thread-id "owner" :wait-ms 0})))
              (is (not (fs/exists? marker))))))))))

(deftest selection-is-explicit-and-fails-closed
  (doseq [[available expected] [[{"pwsh" "P" "powershell" "W" "cmd" "C"} "pwsh"]
                              [{"powershell" "W" "cmd" "C"} "powershell"]
                              [{"cmd" "C"} "cmd"]]]
    (is (= expected (:family (shell/select-windows nil available)))))
  (is (= "cmd" (:family (shell/select-windows "cmd" {"pwsh" "P" "cmd" "C"}))))
  (is (thrown? Exception (shell/select-windows "pwsh" {"cmd" "C"})))
  (is (thrown? Exception (shell/select-windows "bash" {"bash" "B"})))
  (is (thrown? Exception (shell/select-windows nil {}))))

(deftest files-directories-and-context
  (local/file-operations-and-directory-choices)
  (local/context-discovery-and-precedence)
  (with-root
    (fn [root]
      (let [path (str (fs/path root "中文 & file.txt"))]
        (files/write-file! root path "第一行\r\nneedle 中文\r\nlast\r\n")
        (is (= "needle 中文" (files/read-file root path {:offset 1 :limit 1})))
        (files/edit! root "中文 & file.txt" "needle" "edited" false)
        (is (= "第一行\r\nedited 中文\r\nlast\r\n" (slurp path))))
      (let [reply (runtime/local-context nil {:workdir root})]
        (is (str/includes? (:shell-instructions reply) "Runner OS: Windows"))))))

(deftest shell-dialects-cwd-env-stdin-exit-and-quotes
  (with-root
    (fn [root]
      (files/write-file! root "quoted 工具.cmd" "@echo batch-output\r\n@exit /b 4\r\n")
      (doseq [family ["powershell" "cmd" "pwsh"]
              :when (or (not= family "pwsh") (fs/which "pwsh.exe"))]
        (testing family
          (with-processes {:shell-family family}
            (fn [rt]
              (let [ps? (not= family "cmd")
                    request {:command (if ps?
                                        "[Console]::Write((Get-Location).Path + '|' + $env:RUNNER_TEST + '|' + [Console]::ReadLine()); [Console]::Error.Write('ERR'); exit 7"
                                        "echo %CD%\"quoted & text\"%RUNNER_TEST% & more & echo ERR 1>&2 & exit /b 7")
                             :workdir root :thread-id "owner" :env {"RUNNER_TEST" "值 with spaces"} :wait-ms 3000}
                    result (processes/start! rt request)
                    machine (tool-execution/result result)]
                (is (= :failed (:status result)))
                (is (= 7 (:exit-code result)))
                (is (str/includes? (:output result) root))
                (is (str/includes? (:output result) "值 with spaces"))
                (is (str/includes? (:output result) "ERR"))
                (when-not ps? (is (str/includes? (:output result) "quoted & text")))
                (is (= family (get-in machine [:shell :shell :family]))))
              (let [batch (start rt root (if (= family "cmd") "\"quoted 工具.cmd\"" "& './quoted 工具.cmd'"))]
                (is (= 4 (:exit-code batch)))
                (is (str/includes? (:output batch) "batch-output")))
              (when (not= family "cmd")
                (is (= 1 (:exit-code (start rt root "Write-Error 'expected-error'; [Console]::Write('must-not-run')"))))
                (is (= 9 (:exit-code (start rt root "cmd.exe /d /c exit 9"))))
                (is (= :completed (:status (start rt root "[Console]::Write('quotes: '' & $ ; 中文')"))))))))))))

(deftest offsets-retention-and-concurrent-output
  (with-root
    (fn [root]
      (with-processes {:shell-family "powershell" :running-buffer-bytes 16 :finished-buffer-bytes 16}
        (fn [rt]
          (let [result (start rt root "[Console]::Write('一二三四五六七八九十')")
                request {:id (:id result) :thread-id "owner" :offset 0 :max-bytes 4 :wait-ms 0}
                a (processes/read-process rt request)
                b (processes/read-process rt (assoc request :offset (:next-offset a)))]
            (is (= :completed (:status result)))
            (is (= "六七八九十" (:output result)))
            (is (= 15 (:dropped-before result)))
            (is (= ["六" 18 "七" 21] [(:output a) (:next-offset a) (:output b) (:next-offset b)]))
            (is (= a (processes/read-process rt request)))
            (is (thrown? Exception (processes/kill! rt {:id (:id result) :thread-id "other"}))))))
      (with-processes {:shell-family "powershell" :running-buffer-bytes 400000 :finished-buffer-bytes 400000}
        (fn [rt]
          (let [result (start rt root "[Console]::Write(('A' * 150000)); [Console]::Error.Write(('B' * 150000))")
                all (processes/read-process rt {:id (:id result) :thread-id "owner" :max-bytes 400000 :wait-ms 0})]
            (is (= :completed (:status all)))
            (is (= 150000 (count (filter #{\A} (:output all)))))
            (is (= 150000 (count (filter #{\B} (:output all)))))))))))

(deftest job-owns-descendants-after-root-exit-and-scoped-kill
  (with-root
    (fn [root]
      (with-processes {:shell-family "powershell" :max-running-per-thread 2}
        (fn [rt]
          (let [a (processes/start! rt {:command "$p=Start-Process $env:ComSpec -ArgumentList '/d /c ping -n 30 127.0.0.1 >nul' -NoNewWindow -PassThru; [Console]::Write($p.Id); exit 0"
                                        :workdir root :thread-id "owner" :turn-id "a" :wait-ms 0})
                a (until #(let [s (processes/read-process rt {:id (:id a) :thread-id "owner" :wait-ms 0})]
                            (when (and (seq (:output s)) (>= (:leftover-processes s) 2)) s)))
                child (str/trim (:output a))
                b (processes/start! rt {:command "Start-Sleep 30" :workdir root
                                        :thread-id "owner" :turn-id "b" :wait-ms 0})]
            (is (re-matches #"[0-9]+" child) child)
            (is (= :running (:status a)))
            (is (pos? (:leftover-processes a)))
            (is (thrown? Exception (start rt root "exit 0")))
            (is (= [(:id a)] (mapv :id (processes/stop-work! rt {:thread-id "owner" :turn-id "a"}))))
            (let [snapshot (processes/read-process rt {:id (:id a) :thread-id "owner" :wait-ms 0})
                  tasks @(process/process ["tasklist.exe" "/FI" (str "PID eq " child) "/NH"] {:out :string})]
              (is (= [:killed :terminate-job 0] ((juxt :status :signal :leftover-processes) snapshot)))
              (is (not (re-find (re-pattern (str "\\s" child "\\s")) (:out tasks)))))
            (is (= :running (:status (processes/read-process rt {:id (:id b) :thread-id "owner" :wait-ms 0}))))
            (is (= [(:id b)] (mapv :id (processes/shutdown! rt))))
            (is (thrown? Exception (start rt root "exit 0")))))))))

(deftest asynchronous-status-uses-explicit-offsets
  (with-root
    (fn [root]
      (with-processes {:shell-family "powershell"}
        (fn [rt]
          (let [started (processes/start! rt {:command "[Console]::Write('A'); while (-not (Test-Path './gate')) { Start-Sleep -Milliseconds 10 }; [Console]::Write('B'); Start-Sleep 30"
                                             :workdir root :thread-id "owner" :wait-ms 0})
                request {:id (:id started) :thread-id "owner" :offset 0 :wait-ms 3000}
                a (processes/read-process rt request)]
            (is (= :running (:status started)))
            (is (= ["A" 1] ((juxt :output :next-offset) a)))
            (is (= a (processes/read-process rt request)))
            (is (thrown? Exception (processes/read-process rt (assoc request :thread-id "other"))))
            (spit (str (fs/path root "gate")) "go")
            (is (= ["B" 2] ((juxt :output :next-offset) (processes/read-process rt (assoc request :offset 1)))))
            (is (= :killed (:status (processes/kill! rt {:id (:id started) :thread-id "owner"}))))))))))

(deftest locks-and-protected-credentials
  (with-root
    (fn [root]
      (let [path (str (fs/path root "user.lock"))
            h (locks/acquire! path false)]
        (try (is (= :locked (try (locks/acquire! path false) (catch Exception e (:code (ex-data e))))))
             (finally (locks/release! h)))
        (let [next (locks/acquire! path false)] (locks/release! next)))
      (let [dir (str (fs/path root "credentials"))
            value {:server "https://example.com" :runner_id "windows-test" :token "test-only"}]
        (credentials/save! dir value)
        (credentials/save! dir value)
        (is (= value (credentials/load! dir)))
        (with-processes {:shell-family "powershell"}
          (fn [rt]
            (let [acl (start rt root "$a=Get-Acl -LiteralPath './credentials/credentials.json'; [Console]::WriteLine($a.AreAccessRulesProtected); foreach($r in $a.Access) { [Console]::WriteLine($r.IdentityReference.Translate([Security.Principal.SecurityIdentifier]).Value) }; [Console]::Write($a.Sddl)")
                  lines (str/split-lines (:output acl))]
              (is (= :completed (:status acl)))
              ;; Protected DACL and only the OWNER RIGHTS SID, not Everyone.
              (is (= ["True" "S-1-3-4"] (vec (butlast lines))))
              (is (str/ends-with? (last lines) "D:P(A;;FA;;;OW)")))))))))

(deftest durable-shell-results-and-orderly-runtime-shutdown
  (with-root
    (fn [root]
      (with-redefs [platform/home-dir (constantly root)]
        (let [opts {:data-dir (str (fs/path root "data")) :runner-id "windows-runtime"}
              call {:op :execute :key [1] :request {:session-id "owner" :turn-id "turn" :workdir root
                    :call {:id "write" :name "write_file" :args {:path "once.txt" :content "once"}}}}
              rt (runtime/start! opts)]
          (try
            (is (= :running (:state (runtime/handle! rt call))))
            (until #(seq (runtime/pending-results rt)))
            (runtime/stop! rt)
            (let [restarted (runtime/start! opts)]
              (try
                (is (= :completed (:state (runtime/handle! restarted call))))
                (is (thrown? Exception (runtime/handle! restarted (assoc-in call [:request :call :args :content] "wrong"))))
                (is (= "once" (slurp (str (fs/path root "once.txt")))))
                (is (= 1 (count (runtime/pending-results restarted))))
                (runtime/handle! restarted {:op :ack :key [1]})
                (is (= [] (runtime/pending-results restarted)))
                (runtime/handle! restarted (-> call (assoc :key [2])
                                              (assoc-in [:request :call] {:id "shell" :name "bash" :args {:command "Start-Sleep 30" :wait_ms 0}})))
                (until #(seq (runtime/pending-results restarted)))
                (runtime/stop! restarted)
                (let [third (runtime/start! opts)]
                  (try (is (= "succeeded" (get-in (first (runtime/pending-results third)) [:result :kind])))
                       (finally (runtime/stop! third))))
                (finally (runtime/stop! restarted))))
            (finally (runtime/stop! rt))))))))

(defn -main [& [mode path & args]]
  (case mode
    "hold" (with-redefs [platform/home-dir (constantly path)]
             (let [rt (runtime/start! {:data-dir (str (fs/path path "data")) :runner-id "owner"})]
               (cli/install-shutdown-hook! rt)
               (processes/start! (:processes rt)
                                 {:command "[IO.File]::WriteAllText((Join-Path (Get-Location) 'child.pid'), [string]$PID); Start-Sleep 60"
                                  :workdir path :thread-id "owner" :wait-ms 0})
               (spit (str (fs/path path "ready")) "ready")
               (loop [] (when-not (fs/exists? (fs/path path "release")) (Thread/sleep 10) (recur))))
             (System/exit 0))
    "lock" (with-redefs [platform/home-dir (constantly path)]
             (let [rt (runtime/start! {:data-dir (str (fs/path path "second")) :runner-id "other"})]
               (runtime/stop! rt))
             (shutdown-agents))
    "cli" (with-redefs [platform/home-dir (constantly path)] (apply cli/-main args))
    "fatal" (let [store (records/open (str (fs/path path "fatal.sqlite")) "windows-fatal")]
              ;; Read-only DB forces a real fatal storage write; no catch/retry.
              (.addShutdownHook (Runtime/getRuntime) (Thread. #(spit (str (fs/path path "hook-ran")) "bad")))
              (records/accept! store [1] {:call "accepted"})
              (sqlite/query (:db store) "PRAGMA query_only = ON" [])
              (try (records/store-result! store [1] {:kind "succeeded" :output "must-not-send"}) (catch Throwable _ nil))
              (System/exit 9))
    (let [{:keys [fail error]} (run-tests 'my-agent-runner.windows-test)]
      (shutdown-agents)
      (when (pos? (+ fail error)) (System/exit 1)))))
