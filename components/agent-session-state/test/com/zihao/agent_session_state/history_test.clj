(ns com.zihao.agent-session-state.history-test
  "What a reader sees when it reads another Thread's history.

   Pure projection: the stored shape comes from `store/load-session`, so no
   database or runtime appears here."
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-session-state.history :as history]))

(defn- round [text & {:keys [thinking tools error status]
                      :or {status :completed}}]
  (cond-> {:status status :text text :thinking (or thinking "") :tools tools}
    error (assoc :error {:message error})))

(defn- tool [name result]
  {:status :completed :call {:id name :name name :args {"path" "a.clj"}}
   :output {:kind "succeeded" :output result}})

(def ^:private state
  {:turns
   {0 {:status :completed
       :user-messages [{:text "read the parser" :source {:kind :agent :thread-id "main" :handle "main"}}]
       :rounds {0 (round "It parses."
                         :thinking "look at the grammar"
                         :tools {"t1" (tool "inspect" "3 failing cases")})}}
    1 {:status :completed
       :user-messages [{:text "now fix them" :source {:kind :human}}]
       :rounds {0 (round "Fixed." :tools {"t2" (tool "shell" "ok")})}}
    2 {:status :paused
       :user-messages [{:text "check again" :source {:kind :human}}]
       :rounds {0 (round "" :status :failed :error "provider timeout")}}}})

(deftest a-reader-learns-who-spoke-and-what-was-said
  (let [result (history/project state)]
    (is (= :summary (:detail result)))
    (is (= 3 (:turn-count result)))
    (is (= [0 1 2] (mapv :turn (:turns result))))
    (is (= {:text "read the parser" :from "main"}
           (first (get-in result [:turns 0 :user])))
        "an agent's message is attributed to the Thread that sent it")
    (is (= {:text "now fix them"}
           (first (get-in result [:turns 1 :user])))
        "the account's own input needs no attribution")
    (is (= "It parses." (get-in result [:turns 0 :answer])))
    (is (= "provider timeout" (get-in result [:turns 2 :highlights 0 :error]))
        "a failed Round reports its public reason")))

(deftest explicit-transcripts-can-still-include-thinking
  (let [transcript (history/project state {:detail :transcript})
        full (history/project state {:detail :full})]
    (is (nil? (get-in transcript [:turns 0 :rounds 0 :thinking])))
    (is (= "look at the grammar" (get-in full [:turns 0 :rounds 0 :thinking]))
        "thinking is opt-in")
    (is (= "3 failing cases" (get-in full [:turns 0 :rounds 0 :tools 0 :result])))
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Unknown detail"
                          (history/project state {:detail "everything"})))))

(deftest summary-collapses-routine-calls-but-keeps-coordinates-for-failures
  (let [good (assoc (tool "bash" "quiet output") :call {:id "z" :name "bash" :args {"command" "pwd"}})
        bad (assoc (tool "bash" "") :call {:id "a" :name "bash" :args {"command" "ls missing"}}
                   :output {:kind "failed" :message "not found"})
        batch (assoc (round nil :tools {"a" bad "z" good})
                     :result {:tool-calls (mapv :call [good bad])})
        data {:turns {3 {:status :completed :answer "Finished"
                         :rounds {0 (round "Checking" :tools {"z" good})
                                  4 (round nil :tools {"z" good})
                                  9 batch 10 (round "Finished")}}}}
        t (first (:turns (history/project data)))
        index (history/project data {:turn 3 :since 4})
        evidence (history/project data {:turn 3 :round 9})]
    (is (= [{:tool "bash" :count 4}] (:tool-counts t)))
    (is (= [10 "Finished"] ((juxt :answer-round :answer) t)))
    (is (= [{:round 0 :text "Checking"} {:round 9 :tools [{:tool "bash" :status "failed"}]}]
           (:highlights t)))
    (is (= [4 9 10] (mapv :round (:rounds index))))
    (is (= [{:tool "bash" :count 2}] (get-in index [:rounds 1 :tool-counts])))
    (is (= [3 9] ((juxt :turn :round) evidence)))
    (is (= [["{\"command\" \"pwd\"}" "quiet output" "succeeded"]
            ["{\"command\" \"ls missing\"}" "Tool failed: not found" "failed"]]
           (mapv (juxt :args :result :status) (:tools evidence)))
        "arguments and model-facing results follow the call order, not tool IDs")
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"requires turn" (history/project data {:round 9})))
    (is (thrown-with-msg? clojure.lang.ExceptionInfo #"No such Round" (history/project data {:turn 3 :round 2})))))

(deftest a-read-is-bounded-and-says-where-to-continue
  (testing "the cursor advances past what was read"
    (let [first-page (history/project state {:max-turns 1})
          second-page (history/project state {:since (:cursor first-page)})]
      (is (= [0] (mapv :turn (:turns first-page))))
      (is (= 1 (:cursor first-page)))
      (is (true? (:truncated? first-page)))
      (is (= [1 2] (mapv :turn (:turns second-page))))
      (is (false? (:truncated? second-page)))))
  (testing "a character budget is a real bound"
    (let [big (assoc-in state [:turns 0 :rounds 0 :text] (apply str (repeat 5000 "x")))
          page (history/project big {:max-chars 1200 :detail :full})]
      (is (= [0] (mapv :turn (:turns page)))
          "the first Turn is still returned, clipped")
      (is (= 1 (:cursor page)))
      (is (true? (:truncated? page)))
      (is (str/ends-with? (get-in page [:turns 0 :rounds 0 :text]) history/elision))
      (is (<= (count (pr-str page)) 1200)
          "the payload never exceeds the budget it was given")))
  (testing "the budget also stops a read part-way through history"
    (let [padded (reduce (fn [s turn-id]
                           (assoc-in s [:turns turn-id :rounds 0 :text]
                                     (apply str (repeat 600 "y"))))
                         state [0 1 2])
          page (history/project padded {:max-chars 1000 :detail :full})]
      (is (< (:cursor page) 3) "the read stopped before the last Turn")
      (is (true? (:truncated? page)))
      (is (<= (count (pr-str page)) 1000))))
  (testing "a round with mostly structural overhead is also bounded"
    (let [calls (into {} (map (fn [i] [(str i) (tool "bash" "")])) (range 300))
          many (assoc-in state [:turns 0 :rounds 0 :tools] calls)
          page (history/project many {:turn 0 :round 0 :max-chars 1000})]
      (is (true? (:truncated? page)))
      (is (= [0 0] ((juxt :turn :round) page)))
      (is (< 0 (count (:tools page)) 300))
      (is (<= (count (pr-str page)) 1000)))))

(deftest an-empty-thread-reads-as-empty
  (let [result (history/project {:turns {}})]
    (is (= [] (:turns result)))
    (is (= 0 (:turn-count result)))
    (is (false? (:truncated? result)))))
