(ns com.zihao.agent-rf2-chat-surface.ui.conversation.shared-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.ui.conversation.shared :as shared]))

(deftest reorder-removes-empty-assistant-placeholders
  (is (= [{:type :user :content "hi"} {:type :assistant :content "hello"}]
         (shared/reorder-items-for-display
          [{:type :user :content "hi"}
           {:type :assistant}
           {:type :assistant :content "hello"}])))
  (testing "receiving assistant output with content stays visible"
    (is (= [{:type :assistant :receiving-assistant-output? true :content "partial"}]
           (shared/reorder-items-for-display
            [{:type :assistant :receiving-assistant-output? true :content "partial"}
             {:type :assistant}])))))

(deftest reorder-can-move-assistant-after-tool-segment
  (let [items [{:type :assistant :content "plan"}
               {:type :tool :tool "bash"}
               {:type :tool :tool "edit"}
               {:type :assistant :content "summary"}]]
    (is (= [:tool :tool :assistant :assistant]
           (map :type (shared/reorder-items-for-display
                       items
                       {:move-assistant-after-tool-segment? true}))))
    (is (= [:assistant :tool :tool :assistant]
           (map :type (shared/reorder-items-for-display items))))))

(deftest consecutive-tools-form-display-groups-across-round-boundaries
  (let [tool-a {:type :tool :step-id "tool-a" :status "completed"}
        tool-b {:type :codex-command :codex-item-id "tool-b" :status :running}
        tool-c {:type :tool :step-id "tool-c" :status "pending"}
        assistant {:type :assistant :step-id "assistant" :content "Useful progress"}
        grouped (shared/group-consecutive-tool-items
                 [tool-a tool-b assistant tool-c])]
    (is (= [shared/tool-group-type :assistant shared/tool-group-type]
           (mapv :type grouped)))
    (is (= [tool-a tool-b] (:items (first grouped))))
    (is (= [tool-c] (:items (last grouped))))
    (is (= {:item-count 2 :tool-count 2 :running-count 1 :pending-count 0 :error-count 0}
           (shared/tool-group-summary (first grouped))))
    (testing "visible assistant output ends a group even when tools span model rounds"
      (is (= assistant (second grouped))))))

(deftest thinking-folds-with-tools-without-counting-as-a-call
  (let [tool-a {:type :tool :step-id "tool-a"}
        thinking {:type :assistant :step-id "thinking" :content "" :thinking "internal reasoning"}
        tool-b {:type :tool :step-id "tool-b"}
        visible (-> [tool-a thinking tool-b]
                    shared/reorder-items-for-display
                    shared/group-consecutive-tool-items)]
    (is (= [shared/tool-group-type] (mapv :type visible)))
    (is (= [:tool :thinking :tool] (mapv :type (:items (first visible)))))
    (is (= "internal reasoning" (get-in visible [0 :items 1 :thinking])))
    (is (= {:item-count 3 :tool-count 2 :running-count 0 :pending-count 0 :error-count 0}
           (shared/tool-group-summary (first visible))))))

(deftest thinking-before-an-answer-folds-without-hiding-the-answer
  (let [answer {:type :assistant :id "answer" :content "Done" :actions [:branch]}
        [thinking reply] (-> [(assoc answer :thinking "Check")]
                             shared/reorder-items-for-display
                             shared/group-consecutive-tool-items)]
    (is (= answer reply))
    (is (= :thinking (:type thinking)))
    (is (= "Check" (:thinking thinking)))))

(deftest failed-and-diff-tools-fold-into-groups-while-media-stays-visible
  (let [ordinary {:type :tool :step-id "ordinary"}
        failed {:type :tool :step-id "failed" :status "failed"}
        artifact {:type :tool :step-id "artifact" :images [{:asset-id "image"}]}
        diff {:type :codex-file-change :codex-item-id "diff" :ui-diff {:available? true}}
        grouped (shared/group-consecutive-tool-items [ordinary failed artifact diff])]
    (is (= [shared/tool-group-type :tool shared/tool-group-type]
           (mapv :type grouped)))
    (is (= [ordinary failed] (:items (first grouped))))
    (is (= artifact (second grouped)))
    (is (= [diff] (:items (last grouped))))
    (is (= {:item-count 2 :tool-count 2 :running-count 0 :pending-count 0 :error-count 1}
           (shared/tool-group-summary (first grouped))))))

(deftest learner-answer-stays-outside-collapsed-tool-groups
  (let [tool-a {:type :tool :step-id "tool-a"}
        answer {:type :tool
                :step-id "answer"
                :tool-kind "learner-answer"
                :display-summary "answer summary"}
        tool-b {:type :tool :step-id "tool-b"}
        grouped (shared/group-consecutive-tool-items [tool-a answer tool-b])]
    (is (= [shared/tool-group-type :tool shared/tool-group-type]
           (mapv :type grouped)))
    (is (= answer (second grouped)))))

(deftest successful-thread-events-stay-outside-collapsed-tool-groups
  ;; A spawn or a send names a Thread, and that reference is what a reader
  ;; follows; folding it into a closed group would hide the one thing the row
  ;; exists to say.
  (let [tool-a {:type :tool :step-id "tool-a" :tool "bash"}
        spawned {:type :tool :step-id "spawn" :tool "spawn_thread"
                 :arg {"name" "parser_scan" "task" "read the parser"}
                 :status "completed"}
        sent {:type :tool :step-id "send" :tool "send_message"
              :arg {"to" "parser_scan" "text" "read the parser"}
              :status "completed"}
        tool-b {:type :tool :step-id "tool-b" :tool "read"}
        grouped (shared/group-consecutive-tool-items [tool-a spawned sent tool-b])]
    (is (= [shared/tool-group-type :tool :tool shared/tool-group-type]
           (mapv :type grouped)))
    (is (= [tool-a] (:items (first grouped))))
    (is (= [tool-b] (:items (last grouped))))))

(deftest unfinished-and-failed-thread-calls-fold-with-ordinary-tools
  (let [items [{:type :tool :id "a" :tool "bash"}
               {:type :tool :id "b" :tool "send_message" :status :pending}
               {:type :tool :id "c" :tool "spawn_thread" :status "running"}
               {:type :tool :id "d" :tool "send_message" :status :completed :success false}
               {:type :tool :id "e" :tool "spawn_thread" :status "failed"}]]
    (doseq [rows [items (mapv #(merge (select-keys % [:type :id]) (shared/outline-fields %)) items)]]
      (let [groups (shared/group-consecutive-tool-items rows)]
        (is (= [rows] (mapv :items groups)))
        (is (= {:item-count 5 :tool-count 5 :pending-count 1 :running-count 1 :error-count 2}
               (shared/tool-group-summary (first groups))))))))

(deftest an-outline-row-groups-the-way-the-rendered-row-does
  ;; What crosses into an incremental outline is `outline-fields`; a grouping
  ;; input dropped there is a row that groups one way in the outline and another
  ;; in the leaf that paints it.
  (let [spawned {:id "spawn" :type :tool :tool "spawn_thread"
                 :arg {"name" "parser_scan" "task" "read the parser"}
                 :thread "parser_scan" :status "completed"}
        plain {:id "plain" :type :tool :tool "bash" :arg {:command "ls"}}
        outline-row (fn [item] (merge {:id (:id item) :type (:type item)}
                                      (shared/outline-fields item)))
        grouped (shared/group-consecutive-tool-items
                 [(outline-row plain) (outline-row spawned)])]
    (is (= [shared/tool-group-type :tool] (mapv :type grouped)))
    (is (= ["plain"] (mapv :id (:items (first grouped))))
        "the ordinary row still groups once its body is gone")
    (is (= "spawn" (:id (second grouped))))))
