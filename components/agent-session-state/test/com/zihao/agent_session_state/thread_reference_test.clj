(ns com.zihao.agent-session-state.thread-reference-test
  "One Thread, named once.

   Every reader of a Thread reference is here in one table: the list row built
   from a summary, the model's `[from ...]` label, a tool receipt, and the pair a
   chip paints. They are the same value, so they are asserted against it instead
   of each restating the naming rule."
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-session-state.interface :as state]
            [com.zihao.agent-session-state.thread-reference :as reference]))

(def ^:private summary
  {:id "7766f773-db53-4cb0-82e1-71b976d54da2"
   :handle "thread-53"
   :title "1565 中控隐藏敏感字段"})

(deftest a-reference-reads-a-summary-and-nothing-else-does
  (is (= {:thread "thread-53" :title "1565 中控隐藏敏感字段"
          :thread-id "7766f773-db53-4cb0-82e1-71b976d54da2"}
         (reference/of summary)))
  (testing "a name with stray whitespace is still one name"
    (is (= "thread-53" (:thread (reference/of (assoc summary :handle " thread-53 ")))))
    (is (nil? (:title (reference/of (assoc summary :title "   "))))
        "a blank title is no title, not a name made of spaces"))
  (testing "a row that names nothing is not a reference"
    (is (nil? (reference/of {:archived? true})))
    (is (nil? (reference/of nil)))))

(deftest provenance-names-a-sender-and-not-the-account
  (is (= {:thread "thread-53" :title nil
          :thread-id "7766f773-db53-4cb0-82e1-71b976d54da2"}
         (reference/from-source {:kind :agent
                                 :thread-id "7766f773-db53-4cb0-82e1-71b976d54da2"
                                 :handle "thread-53"})))
  (testing "the account's own input has no sender to name"
    (is (nil? (reference/from-source {:kind :human})))
    (is (nil? (reference/from-source nil)))
    (is (nil? (reference/from-source {})))))

(deftest the-send-edge-stamps-provenance-from-the-reference
  (is (= {:kind :agent :thread-id "id" :handle "alpha"}
         (reference/source {:thread "alpha" :thread-id "id"})))
  (is (= {:kind :agent :thread-id "id" :handle "alpha"
          :origin {:turn 3 :round 0 :tool-call-id "call-1"}}
         (reference/source {:thread "alpha" :thread-id "id"}
                           {:turn 3 :round 0 :tool-call-id "call-1"})))
  (testing "a Thread created before handles existed still says who it is"
    (is (= {:kind :agent :thread-id "id"}
           (reference/source {:thread-id "id"})))))

(deftest one-name-for-every-reader
  (let [ref (reference/of summary)]
    (is (= "thread-53" (reference/label ref)) "a model passes back the handle")
    (is (= {:thread "thread-53" :title "1565 中控隐藏敏感字段"} (reference/display ref))
        "a reader draws the handle and the title")
    (is (= {:thread "thread-53" :title "1565 中控隐藏敏感字段"} (reference/chip ref nil))
        "without a live card, the snapshot names it"))
  (testing "a Thread with no handle is still a sender, by its id"
    (let [ref (reference/of {:id "old" :title "Old"})]
      (is (= "old" (reference/label ref)))
      (is (= {:thread nil :title "Old"} (reference/display ref))
          "a list row keeps the title it has")
      (is (nil? (reference/chip ref nil))
          "nothing to open, so no chip is offered")))
  (testing "no reader is offered an id to pass where a handle is required"
    (let [ref (reference/of summary)]
      (is (not-any? #(contains? (reference/display ref) %)
                    [:thread-id :id :session-id]))
      (is (not (contains? (reference/chip ref nil) :thread-id))))))

(deftest a-chip-takes-the-live-title-when-the-reader-has-one
  (let [ref (reference/of summary)]
    (is (= {:thread "thread-53" :title "Renamed"}
           (reference/chip ref {:title "Renamed"}))
        "a rename shows on the chip instead of the title it was sent with")
    (is (= {:thread "thread-53" :title "1565 中控隐藏敏感字段"}
           (reference/chip ref {:title nil}))
        "a Thread this reader does not hold keeps the title the row carried")
    (is (= {:thread "thread-53" :title nil}
           (reference/chip (assoc ref :title nil) {:title nil}))
        "a handle is all a chip needs; a title is what a reader is told")))

(deftest the-bricks-interface-forwards-the-same-answers
  (let [ref (state/thread-reference summary)]
    (is (= ref (reference/of summary)))
    (is (= "thread-53" (state/thread-label ref)))
    (is (= {:thread "thread-53" :title "1565 中控隐藏敏感字段"} (state/thread-display ref)))
    (is (= {:thread "thread-53" :title "Live"} (state/thread-chip ref {:title "Live"})))
    (is (= {:kind :agent :thread-id "7766f773-db53-4cb0-82e1-71b976d54da2"
            :handle "thread-53"}
           (state/thread-source ref)))))
