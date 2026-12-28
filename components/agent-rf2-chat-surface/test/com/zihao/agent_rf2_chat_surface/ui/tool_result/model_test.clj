(ns com.zihao.agent-rf2-chat-surface.ui.tool-result.model-test
  (:require
   [clojure.string :as str]
   [clojure.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.ui.tool-result.model :as model]))

(deftest registry-summarizes-every-shipped-tool-for-both-arg-key-shapes
  (testing "camelCase codex/EDN arg shape"
    (doseq [[tool arg expected]
            [["read" {:filePath "src/a.clj"} "src/a.clj"]
             ["read" {:path "src/a.clj"} "src/a.clj"]
             ["ls" {:dirPath "src"} "src"]
             ["grep" {:pattern "foo" :path "src"} "foo in src"]
             ["ripgrep" {:pattern "foo" :path "src"} "foo in src"]
             ["bash" {:command "make coffee"} "make coffee"]
             ["command" {:command "pwd"} "pwd"]
             ["write" {:filePath "src/a.clj"} "src/a.clj"]
             ["edit" {:filePath "src/a.clj"} "src/a.clj"]
             ["clojure_edit" {:filePath "src/a.clj"} "src/a.clj"]
             ["clojure_edit_replace_sexp" {:filePath "src/a.clj"} "src/a.clj"]
             ["apply_patch" {:patch "*** Begin Patch\n*** Update File: src/a.clj\n@@ -1 +1 @@"}
              "Update File: src/a.clj"]
             ["file_change" {:file-path "src/a.clj"} "src/a.clj"]
             ["render_media" {:path "a.png" :media_kind "image"} "a.png"]
             ["eval-clojure" {:code "(+ 1 2)"} "(+ 1 2)"]
             ["eval-clojure-raw" {:raw_input "(+ 1 2)"} "(+ 1 2)"]
             ["Code Mode" "text(1)" "text(1)"]
             ["web_search" {:search_query "clojure"} "clojure"]
             ["view_media" {:path "a.png"} "a.png"]
             ["view_media" {:path "a.png" :objective "check the axis"}
              "a.png — check the axis"]
             ["spawn_thread" {:name "parser_scan" :task "read the parser"}
              "read the parser"]
             ["send_message" {:to "parser_scan" :text "read the parser"}
              "read the parser"]
             ["image_generation" {:prompt "a cat"} "a cat"]]]
      (is (= expected (model/tool-summary {:tool tool :arg arg}))
          (str "summary for " tool))))

  (testing "kebab-case BAML JSON arg shape (after wire-key->keyword)"
    (doseq [[tool arg expected]
            [["read" {:kind "read" :id "c1" :file-path "src/a.clj" :offset 0 :limit 10}
              "src/a.clj"]
             ["ls" {:kind "ls" :id "c2" :dir-path "src" :recursive false}
              "src"]
             ["grep" {:kind "grep" :id "c3" :pattern "foo" :path "src" :options ["-n"]}
              "foo in src"]
             ["bash" {:kind "bash" :id "c4" :command "make coffee" :description "brew"}
              "make coffee"]
             ["write" {:kind "write" :id "c5" :file-path "src/a.clj" :content "x"}
              "src/a.clj"]
             ["edit" {:kind "edit" :id "c6" :file-path "src/a.clj" :old-string "x" :new-string "y"}
              "src/a.clj"]
             ["web_search" {:search-query "clojure"} "clojure"]
             ["view_media" {:kind "view_media" :id "c7" :path "a.png" :objective "check"}
              "a.png — check"]
             ["send_message" {"to" "parser-scan" "text" "read the parser"}
              "read the parser"]]]
      (is (= expected (model/tool-summary {:tool tool :arg arg}))
          (str "summary for " tool)))))

(deftest unknown-tool-falls-back-without-noise-keys
  (testing "envelope keys like :kind/:id/:offset/:limit never pollute the line"
    (is (= "{:query \"abc\"}"
           (model/tool-summary {:tool "custom_dynamic_tool"
                                :arg {:kind "custom_dynamic_tool"
                                      :id "call-1"
                                      :offset 0
                                      :limit 20
                                      :query "abc"}}))))
  (testing "long fallback args are truncated to one line"
    (let [summary (model/tool-summary {:tool "unknown_tool"
                                       :arg {:payload (apply str (repeat 200 "x"))}})]
      (is (<= (count summary) 60))
      (is (not (str/includes? summary "\n"))))))

(deftest summaries-stay-one-line
  (is (= "git status && git diff --stat"
         (model/tool-summary {:tool "bash" :arg {:command "git status && git diff --stat"}})))
  (is (not (str/includes? (model/tool-summary {:tool "bash"
                                               :arg {:command "echo a\necho b"}})
                          "\n"))))

(deftest arg-blocks-ir
  (testing "bash preserves multiline shell text for both wire and keyword keys"
    (let [command "echo 'a;b'\n  pwd"
          expected [{:label "Command" :kind :code :text command :lang "bash"}
                    {:label "workdir" :kind :data :text "/tmp/work"}]]
      (is (= expected (model/tool-arg-blocks "bash" {"workdir" "/tmp/work" "command" command})))
      (is (= expected (model/tool-arg-blocks "bash" {:cmd command :workdir "/tmp/work"})))))
  (testing "eval-clojure renders code as a clojure code block"
    (is (= [{:label "Code" :kind :code :text "(+ 1 2)" :lang "clojure"}]
           (model/tool-arg-blocks "eval-clojure" {:code "(+ 1 2)"})))
    (is (= [{:label "Code" :kind :code :text "(+ 1 2)" :lang "clojure"}]
           (model/tool-arg-blocks "eval-clojure" {:raw_input "(+ 1 2)"})))
    (is (= [{:label "Code" :kind :code :text "(+ 1 2)" :lang "clojure"}
            {:label "Args" :kind :data :text "{:x 1}"}]
           (model/tool-arg-blocks "eval-clojure" {:code "(+ 1 2)" :args {:x 1}}))))
  (testing "tools without a strategy show each map field or one raw block"
    (is (= #{{:label "filePath" :kind :data :text "a.clj"}
             {:label "offset" :kind :data :text "4"}}
           (set (model/tool-arg-blocks "read" {:filePath "a.clj" :offset 4}))))
    (is (= [{:label "Args" :kind :data :text "text(1)"}]
           (model/tool-arg-blocks "Code Mode" "text(1)"))))
  (testing "a prose payload is its own block, and nothing else is dropped"
    (is (= [{:label "Task" :kind :text :text "read the parser"}
            {:label "name" :kind :data :text "parser_scan"}]
           (model/tool-arg-blocks "spawn_thread"
                                  {:name "parser_scan" :task "read the parser"})))
    (is (= [{:label "Message" :kind :text :text "hi there"}
            {:label "to" :kind :data :text "parent"}]
           (model/tool-arg-blocks "send_message" {:to "parent" :text "hi there"})))
    (testing "and a string-keyed (wire) arg map reads the same"
      (is (= [{:label "Message" :kind :text :text "hi there"}
              {:label "to" :kind :data :text "parent"}]
             (model/tool-arg-blocks "send_message" {"to" "parent" "text" "hi there"}))))))

(deftest compact-summary-contract
  (testing "a completed invocation can still report failure in its output"
    (is (true? (:error? (model/compact-summary {:tool "bash" :status :completed :success false}))))
    (is (false? (:error? (model/compact-summary {:tool "bash" :status :completed :success true})))))
  (testing "error markers come from user-error, tool-result-error, or failed status"
    (is (true? (:error? (model/compact-summary {:tool "bash" :user-error {:message "x"}}))))
    (is (true? (:error? (model/compact-summary {:tool "bash" :tool-result-error {:message "x"}}))))
    (is (true? (:error? (model/compact-summary {:tool "bash" :status :failed})))))
  (testing "result preview is suppressed on error"
    (is (nil? (:result-preview (model/compact-summary {:tool "bash"
                                                      :status :failed
                                                      :result "boom"}))))
    (is (= "ok" (:result-preview (model/compact-summary {:tool "bash"
                                                         :status :completed
                                                         :result "ok"})))))
  (testing "running and duration markers"
    (is (true? (:running? (model/compact-summary {:tool "bash" :status :running}))))
    (is (= "1.5 s" (:duration-label (model/compact-summary {:tool "bash"
                                                           :duration-ms 1500})))))
  (testing "learner answers use their semantic summary without exposing raw result JSON"
    (let [summary (model/compact-summary {:tool "learner_answer"
                                          :display-summary "answered question"
                                          :result "raw result"})]
      (is (= "answered question" (:arg-summary summary)))
      (is (nil? (:result-preview summary))))))

(deftest pending-is-not-running
  (doseq [status [:pending "pending" :queued "queued"]]
    (let [summary (model/compact-summary {:tool "read" :status status})]
      (is (true? (:pending? summary)))
      (is (false? (:running? summary))))))

(deftest thread-calls-stand-alone-and-name-the-thread-they-touch
  (testing "a spawn names what it created, from the one reference it committed"
    (is (true? (model/standalone-tool? "spawn_thread")))
    (is (= {:thread "parser_scan" :title "Parser Scan"}
           (model/tool-thread-ref {:tool "spawn_thread"
                                   :ref {:thread "parser_scan" :title "Parser Scan"}}))
        "the pair a chip draws, so the row needs no field of its own")
    (testing "and has no reference to offer before the Thread exists"
      (is (nil? (model/tool-thread-ref {:tool "spawn_thread"
                                        :arg {:name "parser_scan"}})))))
  (testing "a send names where it wrote"
    (is (true? (model/standalone-tool? "send_message")))
    (is (= {:thread "parser-scan" :title "Parser Scan"}
           (model/tool-thread-ref {:tool "send_message"
                                   :ref {:thread "parser-scan" :title "Parser Scan"}
                                   :arg {"to" "parent"}}))
        "the handle the send resolved to wins over the name the model typed")
    (doseq [status [:pending :running :failed :completed]]
      (is (nil? (model/tool-thread-ref {:tool "send_message" :status status
                                        :arg {"to" "unknown"}}))
          "a requested target alone is never a receipt")))
  (testing "a row committed before tools wrote :ref is read through its own fields"
    (is (= {:thread "parser_scan" :title "Parser Scan"}
           (model/tool-thread-ref {:tool "spawn_thread"
                                   :thread "parser_scan"
                                   :title "Parser Scan"})))
    (is (= {:thread "parser-scan" :title "Parser Scan"}
           (model/tool-thread-ref {:tool "send_message"
                                   :to "parser-scan"
                                   :title "Parser Scan"}))))
  (testing "a read row names the Thread it read the same way"
    (is (= {:thread "parser-scan" :title "Parser Scan"}
           (model/tool-thread-ref {:tool "read_thread"
                                   :ref {:thread "parser-scan" :title "Parser Scan"}}))))
  (testing "an ordinary tool is grouped and names no Thread"
    (is (false? (model/standalone-tool? "bash")))
    (is (false? (model/standalone-tool? "custom_dynamic_tool"))
        "an unknown tool never stands alone on its name, which says nothing")
    (is (nil? (model/tool-thread-ref {:tool "bash" :arg {:command "ls"}})))))

(deftest collaboration-event-voice-requires-success
  (doseq [[tool event] [["spawn_thread" :spawned] ["send_message" :sent]]]
    (doseq [outcome [{} {:status :queued} {:status "pending"} {:status :running :success true}
                     {:status :cancelled} {:status "failed"} {:status :completed :success false}
                     {:status "completed" :tool-result-error "unavailable"}]]
      (is (nil? (model/item-event (assoc outcome :tool tool)))))
    (is (= event (model/item-event {:tool tool :status :completed :success true}))))
  (is (= :rendered (model/item-event {:tool "render_media" :status :failed}))))

(deftest a-row-reports-an-event-only-when-its-tool-declares-one
  ;; The event voice is a different sentence from "Tool <name> <args>", so it is
  ;; declared per tool: the closed set keeps a new tool from inventing a kind the
  ;; renderer cannot name.
  (is (= :spawned (model/tool-event "spawn_thread")))
  (is (= :sent (model/tool-event "send_message")))
  (is (= :viewed (model/tool-event "view_media")))
  (is (= :rendered (model/tool-event "render_media")))
  (testing "a tool that is merely grouped reports no event"
    (is (nil? (model/tool-event "bash")))
    (is (nil? (model/tool-event "custom_dynamic_tool"))))
  (testing "every event kind is one the renderer can paint"
    (is (= #{:spawned :sent :viewed :rendered}
           (into #{} (keep (comp model/tool-event key)) model/tool-render-registry)))))
