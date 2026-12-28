(ns com.zihao.agent-rf2-chat-surface.ui.conversation.model-test
  (:require
   [clojure.string :as str]
   [clojure.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.agent-rf2-chat-surface.ui.conversation.model :as model]
   [com.zihao.agent-session-state.interface :as session-state]))

(def state
  {:active-thread-id "t-1"
   :conversation-items-by-thread-id
   {"t-1" [{:type :user
            :step-id "u-1"}
           {:type :assistant
            :step-id "a-1"}
           {:type :tool
            :step-id "tool-1"}
           {:type :user
            :step-id "u-2"}]}})

(deftest retryability-prefers-the-explicit-terminal-outcome-flag
  (is (true? (model/retryable-assistant-error? {:error nil :retryable true})))
  (is (false? (model/retryable-assistant-error? {:error true :retryable false})))
  (is (true? (model/retryable-assistant-error? {:error true}))))

(deftest diff-enhancement-completions-preserve-fallback-semantics
  (let [item {:step-id "tool-1"
              :ui-diff {:available? true :old "old" :new "new"}}
        request-key (model/diff-request-key "t-1" item)
        pending (assoc-in state [:ui :conversation :diff-enhancements request-key]
                          {:status :pending})
        review-diff {:version 2
                     :renderer :plain
                     :rows [{:kind :line
                             :left [{:text "old" :role :remove}]
                             :right [{:text "new" :role :add}]}]}]
    (is (= {:status :ready :review-diff review-diff}
           (get (model/diff-enhancements
                 (model/diff-enhancement-succeeded
                  pending request-key {:available true :review-diff review-diff}))
                request-key)))
    (is (= {:status :unavailable}
           (get (model/diff-enhancements
                 (model/diff-enhancement-succeeded pending request-key {:available false}))
                request-key)))
    (is (= {:status :failed}
           (get (model/diff-enhancements
                 (model/diff-enhancement-failed pending request-key))
                request-key)))
    (testing "a stale completion cannot overwrite a terminal result"
      (is (= pending
             (model/diff-enhancement-succeeded pending "different-key"
                                               {:available true :review-diff review-diff}))))))

(deftest review-diff-context-expands-gaps-without-another-server-request
  (let [request-key "diff-1"
        gap {:kind :gap :id "gap-1-50"
             :left-start 1 :right-start 1 :left-count 50 :right-count 50}
        review-diff {:version 2 :renderer :plain :rows [gap]}
        ui-diff {:old (str/join "\n" (map #(str "old " %) (range 1 51)))
                 :new (str/join "\n" (map #(str "new " %) (range 1 51)))}
        expanded (model/expand-diff-gap-requested state request-key "gap-1-50" :head)
        rows (model/expanded-review-rows review-diff ui-diff
                                         (model/diff-context-for
                                          (model/diff-context expanded) request-key))]
    (is (= 21 (count rows)))
    (is (= (range 1 21) (map :left-line-number (take 20 rows))))
    (is (= 30 (:left-count (last rows))))
    (testing "the global control reveals and then re-collapses every gap"
      (let [revealed (model/toggle-all-diff-context-requested state request-key)
            context (model/diff-context-for (model/diff-context revealed) request-key)]
        (is (= 50 (count (model/expanded-review-rows review-diff ui-diff context))))
        (is (= {} (model/diff-context
                   (model/toggle-all-diff-context-requested revealed request-key))))))))

;; ---------------------------------------------------------------------------
;; Thread references. A chip names a Thread, so it reads exactly what the Thread
;; list reads; the raw store is missing every derived field that answer needs.

(defn- missionary-state
  [seen-at]
  {:rf2/host {:kind :missionary}
   :active-thread-id "parent"
   :ui {:thread-attention {:seen-at seen-at}}
   :resources {session/index-key
               {:status :success
                :data {:sessions
                       {"parent" {:id "parent" :handle "parent"
                                  :status "idle" :activity-at 4000}
                        "child-1" {:id "child-1" :handle "parser-scan"
                                   :title "Parser Scan" :status "running"
                                   :activity-at 5000
                                   :runner-id "runner-1" :workdir "/repo"}}}}
               session/runners-key
               {:status :success
                :data {:runners {"runner-1" {:id "runner-1" :label "Demo Mac"
                                             :directories ["/repo"]}}}}}})

(deftest a-thread-reference-reads-the-same-projection-the-list-reads
  (let [child (get (model/thread-peeks (missionary-state {})) "parser-scan")]
    (testing "a working Thread is working, not idle"
      (is (= "active" (:state child))))
    (testing "the peek card names the runner the way the list does"
      (is (= "Demo Mac" (:runner (:metadata child)))))
    (testing "the chip carries the row's indicator"
      (is (= :running (:attention child))))))

(deftest one-thread-is-named-one-way-in-both-directions
  ;; The bug this pins down: a message that arrived from `thread-53` painted a
  ;; chip reading "thread-53", while the row that mailed `thread-53` painted
  ;; "thread-53 1565 中控隐藏敏感字段" — one Thread, two names, because each
  ;; direction read a different field.
  (let [peeks (model/thread-peeks (missionary-state {}))
        arrived (session-state/thread-reference-from-source
                 {:kind :agent :thread-id "child-1" :handle "parser-scan"})
        mailed {:thread "parser-scan" :title "Parser Scan"}
        renamed (update peeks "parser-scan" assoc :title "Parser Scan v2")]
    (testing "the same Thread, named the same way from either side"
      (is (= {:thread "parser-scan" :title "Parser Scan"}
             (model/thread-chip peeks arrived)))
      (is (= (model/thread-chip peeks arrived)
             (model/thread-chip peeks mailed))))
    (testing "and the live title is what both read, so a rename shows on both"
      (is (= "Parser Scan v2" (:title (model/thread-chip renamed arrived))))
      (is (= "Parser Scan v2" (:title (model/thread-chip renamed mailed)))))
    (testing "a sender this browser does not hold keeps the title it carried"
      (is (= "Parser Scan"
             (:title (model/thread-chip {} {:thread "parser-scan" :title "Parser Scan"})))))
    (testing "a Thread with no handle has nothing to open from either side"
      (is (nil? (model/thread-chip peeks (session-state/thread-reference-from-source
                                          {:kind :agent :thread-id "old"})))))))

(deftest a-thread-reference-reports-settled-work-as-unread
  (let [settled (fn [activity seen-at]
                  (-> (missionary-state seen-at)
                      (update-in [:resources session/index-key :data :sessions "child-1"]
                                 assoc :status "waiting" :activity-at activity)
                      model/thread-peeks
                      (get "parser-scan")
                      :attention))]
    (is (= :unread-completed (settled 5000 {"child-1" 4000})))
    (is (nil? (settled 5000 {"child-1" 5000})))
    (testing "a Thread this browser never marked is not unread"
      (is (nil? (settled 5000 {}))))))
