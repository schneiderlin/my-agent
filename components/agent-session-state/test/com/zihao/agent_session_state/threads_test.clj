(ns com.zihao.agent-session-state.threads-test
  "What one Thread sees of the account's Threads.

   The input is the summary map `store/summaries` returns, so nothing here needs
   a database or a runtime."
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-session-state.threads :as threads]))

(defn- row-map [handle & {:keys [title status parent archived forked activity tags]
                          :or {status :waiting activity 1000}}]
  {:handle handle
   :title (or title handle)
   :status status
   :activity-at activity
   :created-at activity
   :parent-session-id parent
   :archived? (boolean archived)
   :forked? (boolean forked)
   :tags (or tags [])})

(defn- by-id
  "Ids are the summary map's keys; the rows themselves carry handles."
  [rows]
  (into {} (map (fn [[id row]] [id (assoc row :id id)])) rows))

(def ^:private summaries
  (by-id
   {;; the reader
   "self" (row-map "main" :parent "boss" :activity 900 :title "Main")
   "boss" (row-map "boss" :activity 500 :title "Boss")
   "child" (row-map "parser-scan" :parent "self" :activity 950 :title "Parser Scan")
   "sibling" (row-map "reviewer" :parent "boss" :activity 400 :title "Reviewer")
   "stranger" (row-map "definitely" :activity 300 :title "Definitely unrelated")
   "filed" (row-map "filed-away" :activity 200 :archived true :title "Filed away")
   "fork" (row-map "branch-2" :parent "self" :forked true :activity 100 :title "Branch 2")}))

(deftest a-thread-sees-what-the-user-sees-plus-itself
  (let [result (threads/thread-list summaries {:self-id "self"})]
    (is (= 5 (:total result)))
    (is (= ["parser-scan" "main" "boss" "reviewer" "definitely"]
           (mapv :thread (:rows result))))
    (is (false? (:truncated? result)))
    (testing "the app's hidden rows are not in the user's list either"
      (is (not-any? #{"filed-away" "branch-2"} (map :thread (:rows result))))))
  (testing "asking for them widens the list, and the rows say why they were out"
    (let [result (threads/thread-list summaries {:self-id "self"
                                                 :include-archived? true
                                                 :include-forks? true})]
      (is (= 7 (:total result)))
      (is (true? (:archived (first (filter #(= "filed-away" (:thread %)) (:rows result))))))
      (is (true? (:forked (first (filter #(= "branch-2" (:thread %)) (:rows result))))))))
  (testing "a Thread always sees itself, even when it is filed away"
    (is (some #{"filed-away"} (map :thread (:rows (threads/thread-list summaries
                                                                   {:self-id "filed"})))))))

(deftest every-row-says-how-it-stands-to-the-reader
  (let [rows (into {} (map (juxt :thread identity))
                   (:rows (threads/thread-list summaries {:self-id "self"})))]
    (is (= "self" (:relation (rows "main"))))
    (is (= "child" (:relation (rows "parser-scan")))
        "a spawn is visible as such")
    (is (= "parent" (:relation (rows "boss"))))
    (is (= "sibling" (:relation (rows "reviewer"))))
    (is (nil? (:relation (rows "definitely"))))
    (is (= "main" (:parent (rows "parser-scan")))
        "a child names the Thread that spawned it")
    (is (= "boss" (:parent (rows "main"))))
    (is (= "waiting" (:status (rows "parser-scan"))))
    (is (= 950 (:last-active-at (rows "parser-scan"))))))

(deftest a-list-is-bounded-and-says-what-it-left-out
  (let [result (threads/thread-list summaries {:self-id "self" :max-rows 2})]
    (is (= ["parser-scan" "main"] (mapv :thread (:rows result))))
    (is (= 5 (:total result)) "the total counts what was visible, not what fit")
    (is (true? (:truncated? result))))
  (is (= 100 (count (:rows (threads/thread-list
                             (by-id (into {} (map (fn [n] [(str n) (row-map (str "t" n))])
                                                  (range 400))))
                             {:max-rows 1000}))))
      "the row cap is clamped, not trusted"))

(deftest a-thread-without-a-handle-is-listed-but-not-addressed
  (let [rows (:rows (threads/thread-list
                      (by-id {"old" (assoc (row-map nil :title "Old") :id "old")})
                      {:self-id "self"}))]
    (is (= ["Old"] (mapv :title rows)))
    (is (not (contains? (first rows) :thread))
        "no handle means nothing to address, so no handle is offered")))

(deftest rows-carry-no-ids
  (is (not-any? :id (:rows (threads/thread-list summaries {:self-id "self"})))
      "threads are addressed by handle; a payload that offers ids invites misuse"))
