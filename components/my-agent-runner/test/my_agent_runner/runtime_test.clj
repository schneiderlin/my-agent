(ns my-agent-runner.runtime-test
  (:require [babashka.fs :as fs]
            [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is run-tests]]
            [db.sqlite :as sqlite]
            [my-agent-runner.bounded-text :as bounded]
            [my-agent-runner.cli :as cli]
            [my-agent-runner.directories :as directories]
            [my-agent-runner.execution-records :as records]
            [my-agent-runner.locks :as locks]
            [my-agent-runner.memory :as memory]
            [my-agent-runner.plugins :as plugins]
            [my-agent-runner.processes :as processes]
            [my-agent-runner.runtime :as runtime]
            [my-agent-runner.tools.execution :as execution]))

(defn until [f]
  (let [deadline (+ (System/nanoTime) 5000000000)]
    (loop []
      (or (f) (if (> (System/nanoTime) deadline) (throw (ex-info "Timed out" {}))
                (do (Thread/sleep 5) (recur)))))))

(defn with-runner [f]
  (let [root (str (fs/create-temp-dir {:prefix "runner-v2-"}))]
    (with-redefs [locks/runner-lock-path (constantly (str (fs/path root "runner.lock")))]
      (let [rt (runtime/start! {:data-dir root :runner-id "r" :interval-ms 20})]
        (try (f root rt) (finally (runtime/stop! rt) (fs/delete-tree root)))))))

(defn call [root key name args]
  {:op :execute :key key :request {:session-id "s" :runner-id "r" :workdir root
                                  :call {:id (str (last key)) :name name :args args}}})
(defn completed [rt key]
  (until #(let [r (runtime/handle! rt {:op :poll :key key})] (when (= :completed (:state r)) r))))

(deftest unknown-tool-is-a-completed-failure-not-a-protocol-rejection
  (with-runner
    (fn [root rt]
      (let [request (call root [1] "future_tool" {"env" "opaque to this Runner"})]
        (is (thrown? Exception (runtime/handle! rt (assoc-in request [:request :call :name] nil))))
        (runtime/handle! rt request)
        (let [{:keys [result] :as receipt} (completed rt [1])]
          (is (= ["failed" "unsupported_tool" false] ((juxt :kind :code :retryable) result)))
          (is (= receipt (runtime/handle! rt request))))))))

(deftest machine-tools-use-the-thread-worktree
  (with-runner
    (fn [root rt]
      (let [project (str (fs/path root "project"))
            sibling (str (fs/path root "sibling"))
            git! (fn [& args]
                   (let [process (.start (doto (ProcessBuilder. (into ["git"] args))
                                          (.directory (fs/file project))))]
                     (assert (zero? (.waitFor process)) (str args))))
            run! (fn [key name args]
                   (runtime/handle! rt (call project [key] name args))
                   (:result (completed rt [key])))]
        (fs/create-dirs project)
        (git! "init" "-q")
        (git! "-c" "user.name=Test" "-c" "user.email=test@example.com" "commit" "--allow-empty" "-qm" "initial")
        (git! "worktree" "add" "-q" "--detach" sibling "HEAD")
        (spit (str (fs/path project "marker")) "original")
        (is (= "succeeded" (:kind (run! 1 "switch_worktree" {:path sibling}))))
        (is (= "succeeded" (:kind (run! 2 "write_file" {:path "marker" :content "switched"}))))
        (fs/create-dirs (fs/path sibling "nested"))
        (spit (str (fs/path sibling "nested" "marker")) "nested")
        (let [cmd (if (fs/windows?) "[Console]::Write($env:TAG + (Get-Content -Raw marker))"
                                    "printf %s \"$TAG\"; cat marker")
              bash #(run! %1 "bash" {:command cmd :workdir %2 :env {"TAG" "dir:"}})]
          (is (= "dir:nested" (:output (bash 8 "nested"))))
          (is (= "dir:original" (:output (bash 9 project))))
          (is (= "failed" (:kind (run! 10 "bash" {:command "echo ran > unexpected" :workdir "missing"}))))
          (is (not (fs/exists? (fs/path sibling "unexpected")))))
        (is (= "switched" (:output (run! 3 "bash" {:command (if (fs/windows?)
                                                              "Get-Content -Raw marker"
                                                              "cat marker")}))))
        (is (= "original" (slurp (str (fs/path project "marker")))))
        (git! "worktree" "remove" "--force" sibling)
        (doseq [[key name args] [[4 "read_file" {:path "marker"}] [5 "bash" {:command "echo unexpected"}]]]
          (let [failure (run! key name args)]
            (is (= "failed" (:kind failure)))
            (is (str/includes? (:message failure) "switch_worktree"))))
        (is (= "succeeded" (:kind (run! 6 "switch_worktree" {}))))
        (is (= "original" (:output (run! 7 "read_file" {:path "marker"}))))))))

(deftest memory-tools-use-runtime-session-not-workdir-or-tool-arguments
  (with-runner
    (fn [root rt]
      (let [other-workdir (str (fs/path root "other-workdir"))
            run! (fn [key session-id workdir name args]
                   (runtime/handle! rt (assoc-in (call workdir [key] name args) [:request :session-id] session-id))
                   (:result (completed rt [key])))]
        (is (= "" (:output (run! 1 "s" root "read_memory" {}))))
        (is (not (fs/exists? (fs/path root "router-memory"))))
        (is (= "succeeded" (:kind (run! 2 "s" root "edit_memory" {"old_string" "" "new_string" "top\n猫\n猫"}))))
        (is (= "猫" (:output (run! 3 "s" other-workdir "read_memory" {:offset 1 :limit 1}))))
        (is (= "" (:output (run! 4 "other" root "read_memory" {}))))
        (is (= "failed" (:kind (run! 5 "s" root "edit_memory" {:old_string "猫" :new_string "dog"}))))
        (is (= "succeeded" (:kind (run! 6 "s" other-workdir "edit_memory"
                                          {:old_string "猫" :new_string "dog" :replace_all true}))))
        (is (= "failed" (:kind (run! 7 "s" root "edit_memory" {:old_string "" :new_string "replace"}))))
        (is (= "failed" (:kind (run! 8 "s" root "edit_memory"
                                       {:old_string "dog" :new_string "x" :path "outside.md" :thread_id "other"}))))
        (is (= "failed" (:kind (run! 9 "../outside" root "edit_memory" {:old_string "" :new_string "escape"}))))
        (is (= "failed" (:kind (run! 10 "s" root "read_memory" {:limit -1}))))
        (is (= "top\ndog\ndog" (slurp (str (fs/path root "router-memory" "s.md")) :encoding "UTF-8")))
        (is (not (fs/exists? (fs/path root "outside.md"))))))))

(deftest memory-preview-reads-the-original-document-for-one-thread
  (with-runner
    (fn [root {:keys [memory-store]}]
      (let [source "# 工作进度\n\n- Waiting\n"
            path (str (fs/path (fs/real-path root) "router-memory" "router-one.md"))]
        (is (nil? (memory/preview memory-store "router-one")))
        (is (not (fs/exists? path)))
        (memory/edit-memory! memory-store "router-one" {:old-string "" :new-string source})
        (memory/edit-memory! memory-store "router-two" {:old-string "" :new-string "Different memory"})
        (is (= {:path path :source source} (memory/preview memory-store "router-one")))
        (is (nil? (memory/preview memory-store "fork-one")))
        (is (thrown? Exception (memory/preview memory-store "../outside")))))))

(deftest memory-read-bounds-a-single-long-line
  (with-runner
    (fn [root rt]
      (let [text (str "head" (apply str (repeat bounded/tool-return-bytes "x")) "tail")]
        (runtime/handle! rt (call root [1] "edit_memory" {:old_string "" :new_string text}))
        (is (= "succeeded" (get-in (completed rt [1]) [:result :kind])))
        (runtime/handle! rt (call root [2] "read_memory" {:limit 1}))
        (let [{:keys [output truncated]} (:result (completed rt [2]))]
          (is (true? truncated))
          (is (<= (alength (.getBytes output "UTF-8")) bounded/tool-return-bytes))
          (is (str/starts-with? output "head"))
          (is (str/ends-with? output "tail")))))))

(deftest memory-patch-validates-entire-patch-before-changing-storage
  (with-runner
    (fn [root rt]
      (let [run! (fn [key body]
                   (runtime/handle! rt (call root [key] "edit_memory"
                                             {:patch (str "*** Begin Patch\n" body "\n*** End Patch")}))
                   (:kind (:result (completed rt [key]))))
            dir (fs/path root "router-memory")
            memory (str (fs/path dir "s.md"))]
        (is (= "failed" (run! 1 "*** Add File: memory.md\n+seed\n*** Add File: other.md\n+bad")))
        (is (not (fs/exists? dir)))
        (is (= "succeeded" (run! 2 "*** Add File: memory.md\n+seed\n+end")))
        (doseq [[idx body] (map-indexed vector ["*** Delete File: memory.md"
                                                "*** Update File: memory.md\n*** Move to: elsewhere.md\n@@\n-seed\n+changed"
                                                "*** Update File: ./memory.md\n@@\n-seed\n+changed"
                                                "*** Update File: memory.md\n@@\n-seed\n+changed\n@@\n-missing\n+nope"
                                                "*** Update File: memory.md\n@@\n-seed\n+changed\ninvalid tail"
                                                "*** Add File: memory.md\n+overwrite"])]
          (is (= "failed" (run! (+ 3 idx) body))))
        (is (= "seed\nend" (slurp memory)))
        (is (= ["s.md"] (mapv fs/file-name (fs/list-dir dir))))
        (is (= "succeeded" (run! 10 "*** Update File: memory.md\n@@\n-end\n+updated\n*** End of File")))
        (is (= "seed\nupdated" (slurp memory)))))))

(deftest memory-refuses-symlink-target-or-parent
  (with-runner
    (fn [root rt]
      (let [dir (fs/path root "router-memory")
            outsider (fs/create-dir (fs/path root "outsider"))
            target (fs/path outsider "s.md")
            leaf (fs/path dir "s.md")
            run! (fn [key name args]
                   (runtime/handle! rt (call root [key] name args))
                   (:kind (:result (completed rt [key]))))]
        (spit (str target) "private")
        (fs/create-sym-link dir outsider)
        (is (= "failed" (run! 1 "read_memory" {})))
        (is (= "failed" (run! 2 "edit_memory" {:old_string "private" :new_string "wrong"})))
        (fs/delete dir)
        (fs/create-dir dir)
        (fs/create-sym-link leaf target)
        (is (= "failed" (run! 3 "read_memory" {})))
        (is (= "failed" (run! 4 "edit_memory" {:old_string "private" :new_string "wrong"})))
        (fs/delete leaf)
        (fs/create-sym-link leaf (fs/path outsider "missing.md"))
        (is (= "failed" (run! 5 "edit_memory" {:old_string "" :new_string "wrong"})))
        (is (= "private" (slurp (str target))))
        (is (not (fs/exists? (fs/path outsider "missing.md"))))))))

(deftest concurrent-memory-edits-retain-each-change
  (with-runner
    (fn [root rt]
      (runtime/handle! rt (call root [0] "edit_memory"
                                {:old_string "" :new_string (apply str (map #(str "before-" % "\n") (range 12)))}))
      (is (= "succeeded" (get-in (completed rt [0]) [:result :kind])))
      (doseq [idx (range 12)]
        (runtime/handle! rt (call root [(inc idx)] "edit_memory"
                                  {:old_string (str "before-" idx "\n") :new_string (str "after-" idx "\n")})))
      (doseq [idx (range 12)]
        (is (= "succeeded" (get-in (completed rt [(inc idx)]) [:result :kind]))))
      (is (= (mapv #(str "after-" %) (range 12))
             (str/split-lines (slurp (str (fs/path root "router-memory" "s.md")))))))))

(deftest ordinary-apply-patch-can-change-multiple-workspace-files
  (with-runner
    (fn [root rt]
      (let [project (fs/create-dir (fs/path root "project"))]
        (spit (str (fs/path project "old.md")) "keep\nold\n")
        (spit (str (fs/path project "remove.txt")) "remove")
        (runtime/handle! rt (call (str project) [1] "apply_patch"
                                  {:patch (str "*** Begin Patch\n*** Add File: new/file.md\n+new\n"
                                               "*** Update File: old.md\n*** Move to: renamed.md\n@@\n keep\n-old\n+updated\n"
                                               "*** Delete File: remove.txt\n*** End Patch")}))
        (is (= "succeeded" (get-in (completed rt [1]) [:result :kind])))
        (is (= "new" (slurp (str (fs/path project "new/file.md")))))
        (is (= "keep\nupdated\n" (slurp (str (fs/path project "renamed.md")))))
        (is (not (fs/exists? (fs/path project "old.md"))))
        (is (not (fs/exists? (fs/path project "remove.txt"))))))))

(deftest running-shell-result-tells-the-model-how-to-resume
  (doseq [[output offset] [["" 0] ["正在运行" 42]]]
    (let [snapshot {:id "proc-existing" :status :running :output output :next-offset offset}
          receipt (execution/result snapshot)
          text (:output receipt)]
      (is (str/includes? text "running"))
      (is (str/includes? text (str "bash_status with process_id=proc-existing and offset=" offset)))
      (when (seq output)
        (is (str/includes? text output)))
      (is (= snapshot (:shell receipt)))))
  (is (= "done" (:output (execution/result {:status :completed :exit-code 0 :output "done"})))))

(deftest concurrent-duplicate-and-conflicting-execute
  (with-runner
    (fn [root rt]
      (let [key ["s" 1 1 "bash"] request (call root key "bash" {:command "printf x >> count; sleep .05; printf done"})
            gate (promise)
            attempts (doall (repeatedly 16 #(future @gate (runtime/handle! rt request))))]
        (deliver gate true)
        (doseq [attempt attempts] (is (contains? #{:running :completed} (:state @attempt))))
        (is (thrown? Exception (runtime/handle! rt (assoc-in request [:request :call :args :command] "printf wrong"))))
        (runtime/set-transport! rt nil)
        (let [result (completed rt key)]
          (is (= "done" (get-in result [:result :output])))
          (is (= "x" (slurp (str (fs/path root "count")))))
          (is (= result (runtime/handle! rt request)))
          (is (= :completed (get-in result [:result :shell :status])))
          (is (= 0 (get-in result [:result :shell :exit-code]))))
        (is (nil? (runtime/quiesce-for-account-change! rt)))
        (is (thrown? Exception (runtime/begin-update! rt (constantly :launched))))
        (is (= {:state :delivered} (runtime/handle! rt {:op :ack :key key})))
        (is (thrown? Exception (runtime/begin-update! rt #(throw (ex-info "launch failed" {})))))
        (is (= {:state :delivered} (runtime/handle! rt request)))
        (is (thrown? Exception (runtime/handle! rt (assoc-in request [:request :workdir] "/other"))))
        (is (= :launched (runtime/begin-update! rt (constantly :launched))))
        (is (thrown? Exception (runtime/handle! rt request)))))))

(deftest original-tools-edit-image-and-shell-cursors
  (with-runner
    (fn [root rt]
      (runtime/handle! rt (call root [1] "write_file" {:path "a" :content "before"}))
      (completed rt [1])
      (runtime/handle! rt (call root [2] "edit_file" {:path "a" :old_string "before" :new_string "after"}))
      (let [saved (completed rt [2])]
        (is (= "edited" (get-in saved [:result :output])))
        (is (nil? (get-in saved [:result :diff]))))
      (runtime/handle! rt (call root [3] "read_file" {:path "a"}))
      (is (= "after" (get-in (completed rt [3]) [:result :output])))
      ;; Equal old/new writes nothing and says so, rather than claiming an edit.
      (runtime/handle! rt (call root [8] "edit_file" {:path "a" :old_string "after" :new_string "after"}))
      (is (= "no change" (get-in (completed rt [8]) [:result :output])))
      (spit (str (fs/path root "image.png")) "image bytes")
      (runtime/handle! rt (call root [4] "view_media" {:path "image.png"}))
      (let [image (get-in (completed rt [4]) [:result :image])]
        (fs/delete (fs/path root "image.png"))
        (is (= "aW1hZ2UgYnl0ZXM=" (:data_base64 image)))
        (is (= image (get-in (completed rt [4]) [:result :image]))))
      (runtime/handle! rt (call root [5] "bash" {:command "printf first; sleep 60" :wait_ms 0}))
      (let [id (get-in (completed rt [5]) [:result :shell :id])]
        (runtime/handle! rt (call root [6] "bash_status" {:process_id id :offset 0 :wait_ms 0}))
        (let [saved (completed rt [6])]
          (is (= id (get-in saved [:result :shell :id])))
          (runtime/handle! rt (call root [7] "bash_kill" {:process_id id}))
          (is (= :killed (get-in (completed rt [7]) [:result :shell :status])))
          (is (= saved (runtime/handle! rt (call root [6] "bash_status" {:process_id id :offset 0 :wait_ms 0})))))))))

(deftest unified-execution-tools-follow-the-bash-process
  (with-runner
    (fn [root rt]
      (runtime/handle! rt (assoc-in (call root [1] "bash" {:command "printf prefixTAIL; sleep 60" :wait_ms 0})
                                   [:request :unified_execution] true))
      (let [start (:result (completed rt [1]))
            id (get-in start [:shell :id])]
        (is (str/includes? (:output start) (str "execution_status with execution_id=" id)))
        (runtime/handle! rt (call root [2] "execution_status" {:execution_id id :offset 6 :wait_ms 5000}))
        (let [receipt (:result (completed rt [2]))]
          (is (= {:id id :status :running :output "TAIL" :next-offset 10}
                 (select-keys (:shell receipt) [:id :status :output :next-offset])))
          (is (str/includes? (:output receipt) (str "execution_status with execution_id=" id))))
        (runtime/handle! rt (call root [3] "execution_cancel" {:execution_id id}))
        (is (= :killed (get-in (completed rt [3]) [:result :shell :status])))
        (runtime/handle! rt (call root [4] "bash_status" {:process_id id :wait_ms 0}))
        (is (= :killed (get-in (completed rt [4]) [:result :shell :status])))))))

(deftest managed-executable-reads-utf8-input-through-eof
  (with-runner
    (fn [root rt]
      (let [input "{\"output\":\"你好\"}"
            receipt (processes/start! (:processes rt)
                                     {:executable "/bin/cat" :input input :workdir root
                                      :thread-id "s" :wait-ms 5000})]
        (is (= {:status :completed :exit-code 0 :output input}
               (select-keys receipt [:status :exit-code :output])))))))

(deftest plugin-calls-use-the-frozen-package-and-shared-execution-tools
  (with-runner
    (fn [root rt]
      (let [dir (fs/create-dirs (fs/path (:plugin-dir rt) "demo"))
            executable (fs/path dir "demo")
            request (call root [1] "demo_echo" {:example/value {"some_key" "你好"}})]
        (spit (str (fs/path dir "plugin.json"))
              (json/write-str {:id "demo" :version "1" :protocol 1 :entry "demo"
                               :tools [{:name "demo_echo" :description "Echo input." :input_schema {:type "object"}}]}))
        (spit (str executable) "#!/bin/sh\ncat > received.json\nprintf '%s' '{\"output\":\"你好\"}'\n")
        (fs/set-posix-file-permissions executable "rwx------")
        (runtime/handle! rt request)
        (is (= "unsupported_tool" (get-in (completed rt [1]) [:result :code])))
        (runtime/handle! rt (-> (call root [2] "demo_echo" {}) (assoc-in [:request :runner_plugin_id] "another")))
        (is (= "failed" (get-in (completed rt [2]) [:result :kind])))
        (is (not (fs/exists? (fs/path root "received.json"))))
        (runtime/handle! rt (-> (call root [3] "demo_echo" {:example/value {"some_key" "你好"}})
                               (assoc-in [:request :runner_plugin_id] "demo")))
        (is (= "你好" (get-in (completed rt [3]) [:result :output])))
        (is (= {"tool" "demo_echo" "args" {"example/value" {"some_key" "你好"}}}
               (json/read-str (slurp (str (fs/path root "received.json"))))))
        ;; Start without the initial ten-second wait so the test can examine the
        ;; same running execution through its public status and cancel tools.
        (spit (str executable) "#!/bin/sh\ncat >/dev/null\nwhile [ ! -f release ]; do sleep .02; done\nprintf '%s' '{\"output\":\"finished\"}'\n")
        (let [scope {:thread-id "s" :turn-id "0" :workdir root}
              tool {:plugin-id "demo" :name "demo_echo" :args {}}
              start! #(execution/start! (:processes rt) scope (plugins/launch-request (:plugin-dir rt) tool))
              id (:id (start!))]
          (runtime/handle! rt (call root [4] "execution_status" {:execution_id id :wait_ms 0}))
          (is (= [id :running] ((juxt :id :status) (get-in (completed rt [4]) [:result :shell]))))
          (spit (str (fs/path root "release")) "")
          (runtime/handle! rt (call root [5] "execution_status" {:execution_id id :wait_ms 3000}))
          (is (= "finished" (get-in (completed rt [5]) [:result :output])))
          (fs/delete (fs/path root "release"))
          (let [id (:id (start!))]
            (runtime/handle! rt (call root [6] "execution_cancel" {:execution_id id}))
            (is (= [id :killed] ((juxt :id :status) (get-in (completed rt [6]) [:result :shell]))))))))))

(deftest plugin-stream-resumes-at-a-complete-utf8-event
  (with-runner
    (fn [root rt]
      (let [dir (fs/create-dirs (fs/path (:plugin-dir rt) "stream"))
            executable (fs/path dir "demo")
            first-line "{\"output\":\"一秒\"}\n"
            offset (alength (.getBytes first-line "UTF-8"))]
        (spit (str (fs/path dir "plugin.json"))
              (json/write-str {:id "stream" :version "1" :protocol 1 :entry "demo"
                               :tools [{:name "demo_stream" :description "Stream output."
                                        :input_schema {:type "object"} :output_mode "ndjson"}]}))
        (spit (str executable)
              (str "#!/bin/sh\ncat >/dev/null\nprintf '%s' '" first-line "{\"output\":\"半'\n"
                   "while [ ! -f release ]; do sleep .02; done\nprintf '%s\\n' '行\"}' '{\"output\":\"done\"}'\n"))
        (fs/set-posix-file-permissions executable "rwx------")
        (let [{:keys [id]} (execution/start! (:processes rt)
                             {:thread-id "s" :turn-id "0" :workdir root}
                             (plugins/launch-request (:plugin-dir rt) {:plugin-id "stream" :name "demo_stream" :args {}}))
              status! (fn [n offset wait-ms]
                        (runtime/handle! rt (call root [n] "execution_status" {:execution_id id :offset offset :wait_ms wait-ms}))
                        (:result (completed rt [n])))
              first (status! 1 0 3000)]
          (is (= ["一秒" offset :running] ((juxt :output :next-offset :status) (:shell first))))
          (is (= ["" offset] ((juxt :output :next-offset) (:shell (status! 2 offset 50)))))
          (spit (str (fs/path root "release")) "")
          (is (= :completed (:status (processes/await-process (:processes rt) {:thread-id "s" :id id :wait-ms 3000}))))
          (is (= ["半行\ndone" :completed] ((juxt :output :status) (:shell (status! 3 offset 0))))))))))

(deftest reopen-retains-result-and-fails-unfinished-without-rerun
  (let [root (str (fs/create-temp-dir {:prefix "runner-reopen-"}))
        opts {:data-dir root :runner-id "r" :interval-ms 20}]
    (with-redefs [locks/runner-lock-path (constantly (str (fs/path root "runner.lock")))]
      (try
        (let [rt (runtime/start! opts)]
          (try
            (runtime/handle! rt (call root [1] "write_file" {:path "a" :content "durable"}))
            (completed rt [1])
            ;; Persist acceptance without starting a worker, modelling process loss.
            (records/accept! (:store rt) [2] (:request (call root [2] "write_file" {:path "never" :content "wrong"})))
            (finally (runtime/stop! rt))))
        (let [rt (runtime/start! opts)]
          (try
            (is (= "written" (get-in (completed rt [1]) [:result :output])))
            (is (= "execution_interrupted" (get-in (completed rt [2]) [:result :code])))
            (runtime/handle! rt (call root [2] "write_file" {:path "never" :content "wrong"}))
            (is (not (fs/exists? (fs/path root "never"))))
            (runtime/handle! rt {:op :ack :key [1]})
            (finally (runtime/stop! rt))))
        (let [rt (runtime/start! opts)]
          (try (is (= {:state :delivered} (runtime/handle! rt {:op :ack :key [1]})))
               (finally (runtime/stop! rt))))
        (finally (fs/delete-tree root))))))

(defn- process-options [root]
  {:data-dir (str (fs/path root "data")) :runner-id "r" :interval-ms 20})

(defn- held-call [root]
  (call root [1] "bash" {:command "echo $$ > child.pid; printf x >> count; sleep 60" :wait_ms 60000}))

(defn- hold! [root]
  (let [rt (runtime/start! (process-options root))]
    (cli/install-shutdown-hook! rt)
    (runtime/set-transport! rt {:send-directories! #(spit (str (fs/path root "advertised.edn")) (pr-str %))})
    (runtime/handle! rt (held-call root))
    (runtime/handle! rt (call root [2] "write_file" {:path "saved" :content "durable"}))
    (until #(and (fs/exists? (fs/path root "child.pid")) (= :completed (:state (runtime/handle! rt {:op :poll :key [2]})))))
    (spit (str (fs/path root "ready")) "ready")
    @(promise)))

(defn- recover! [root expected]
  (let [rt (runtime/start! (process-options root))]
    (try
      (let [saved (runtime/handle! rt {:op :poll :key [1]})]
        (assert (= expected (get-in saved [:result :kind])))
        (if (= "failed" expected)
          (assert (= "execution_interrupted" (get-in saved [:result :code])))
          (assert (= :killed (get-in saved [:result :shell :status]))))
        (assert (= saved (runtime/handle! rt (held-call root)))))
      (assert (= "durable" (slurp (str (fs/path root "saved")))))
      (assert (= "x" (slurp (str (fs/path root "count")))))
      (doseq [key [[1] [2]]]
        (assert (= {:state :delivered} (runtime/handle! rt {:op :ack :key key}))))
      (finally (runtime/stop! rt)))))

(defn- fatal-call [root]
  (call root [1] "bash" {:command "printf ready > ready; while [ ! -f release ]; do sleep .02; done; printf x >> count" :wait_ms 3000}))

(defn -main [& [mode root & args]]
  (try
    (if (or (nil? mode) (= "unit" mode))
      (let [{:keys [fail error]} (run-tests 'my-agent-runner.runtime-test)]
        (when (pos? (+ fail error)) (System/exit 1)))
      (do
        (System/setProperty "user.home" root)
        (case mode
          "hold" (hold! root)
          "recover" (recover! root (first args))
          "lock" (let [rt (runtime/start! {:data-dir (str (fs/path root "second")) :runner-id "other"})] (runtime/stop! rt))
          "cli" (apply cli/-main args)
          "check-config" (assert (= (set args) (set (directories/directories (directories/open-config (str (fs/path root "data/directories.edn")))))))
          "fatal" (let [rt (runtime/start! (process-options root))]
                    (cli/install-shutdown-hook! rt)
                    (runtime/handle! rt (fatal-call root))
                    (until #(fs/exists? (fs/path root "ready")))
                    (sqlite/query (:db (:store rt)) "PRAGMA query_only = ON" [])
                    (spit (str (fs/path root "release")) "go")
                    @(promise))
          "recover-fatal" (let [rt (runtime/start! (process-options root))]
                            (try (assert (= "execution_interrupted" (get-in (runtime/handle! rt (fatal-call root)) [:result :code])))
                                 (assert (= "x" (slurp (str (fs/path root "count")))))
                                 (finally (runtime/stop! rt))))
          (throw (ex-info "Unknown mode" {:mode mode})))))
    (finally (shutdown-agents))))
