(ns com.zihao.agent-session.tag-test
  "Thread tags at the store layer: vocabulary ownership, membership writes, and
   the summary/index reads that carry them."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing use-fixtures]]
            [missionary.core :as m]
            [com.zihao.agent-session.interface :as sessions]
            [com.zihao.agent-session.store :as store]
            [com.zihao.agent-session.tag :as tag])
  (:import [java.nio.file Files]
           [java.util.concurrent LinkedBlockingQueue TimeUnit]))

(def ^:dynamic *db* nil)
(def ^:dynamic *notices* nil)

(use-fixtures :each
  (fn [test!]
    (let [dir (.toFile (Files/createTempDirectory "session-tags-"
                        (make-array java.nio.file.attribute.FileAttribute 0)))
          path (.getPath (io/file dir "sessions.sqlite"))]
      (try
        (binding [*db* (store/open! path) *notices* (atom [])]
          (test!))
        (finally (doseq [file (reverse (file-seq dir))] (io/delete-file file)))))))

(defn- changed!
  [user-id patch]
  (swap! *notices* conj [user-id patch]))

(def ^:private options {:changed! changed! :clock (constantly 1000)})

(defn- error-code [f]
  (try (f) nil (catch clojure.lang.ExceptionInfo error (:code (ex-data error)))))

(defn- thread! [id user-id]
  (store/create! *db* id {:user-id user-id :agent-id "agent" :runner-id "runner"
                         :workdir "/workspace"} options)
  id)

(defn- tag! [user-id name & [color]]
  (tag/create! *db* user-id (cond-> {:name name} color (assoc :color color)) options))

(deftest a-vocabulary-is-private-and-alphabetical
  (let [b (tag! "u" "review")
        a (tag! "u" "Alpha" "blue")
        other (tag! "v" "review")]
    (testing "the catalog keeps one account's tags in case-insensitive order"
      (is (= ["Alpha" "review"] (mapv :name (tag/catalog *db* "u"))))
      (is (= [(:id other)] (mapv :id (tag/catalog *db* "v")))))
    (testing "an omitted color takes a palette slot and a named one is kept"
      (is (= ["gray" "blue"] (mapv :color [b a]))))
    (testing "names are trimmed, case-sensitive and unique per account"
      (is (= "spaced" (:name (tag! "u" "  spaced  ")))
          "trimming happens before the name is stored")
      (is (= :tag_exists (error-code #(tag! "u" "review"))))
      (is (string? (:id (tag! "u" "REVIEW")))
          "a different spelling is a different tag")
      (is (= :invalid_tag (error-code #(tag! "u" "   "))))
      (is (= :invalid_tag (error-code #(tag! "u" (apply str (repeat 33 "x"))))))
      (is (= :invalid_tag (error-code #(tag! "u" "hello" "chartreuse")))))))

(deftest rename-and-recolor-address-one-row
  (let [alpha (tag! "u" "Alpha")
        review (tag! "u" "review")
        thread (thread! "t1" "u")]
    (tag/set-session-tags! *db* "u" thread [(:id alpha)] options)
    (testing "a rename leaves the Thread's membership by id untouched"
      (is (= "Alpha work" (:name (tag/update! *db* "u" (:id alpha) {:name "Alpha work"} options))))
      (is (= [(:id alpha)] (:tags (get (store/summaries *db* "u") thread)))))
    (testing "collisions and unknown ids are rejected rather than merged"
      (is (= :tag_exists (error-code #(tag/update! *db* "u" (:id alpha) {:name "review"} options))))
      (is (= :tag_not_found (error-code #(tag/update! *db* "v" (:id alpha) {:name "x"} options))))
      (is (= :tag_not_found (error-code #(tag/update! *db* "u" "missing" {:name "x"} options))))
      (is (= :invalid_tag (error-code #(tag/update! *db* "u" (:id review) {:color "chartreuse"} options))))
      (is (= ["gray"] (mapv :color (filter #(= (:id %) (:id alpha)) (tag/catalog *db* "u"))))))
    (testing "a recolor rewrites the same row"
      (is (= {:id (:id review) :name "review" :color "purple"}
             (tag/update! *db* "u" (:id review) {:color "purple"} options)))
      (is (= "purple" (:color (tag/update! *db* "u" (:id review) {} options)))))))

(deftest membership-writes-judge-both-sides
  (let [thread (thread! "t1" "u")
        foreign (thread! "t2" "v")
        mine (tag! "u" "mine")
        theirs (tag! "v" "theirs")]
    (testing "a Thread accepts its owner's tags and publishes the new set"
      (is (= {:tag-ids [(:id mine)]}
             (tag/set-session-tags! *db* "u" thread [(:id mine)] options)))
      (is (= {:tags [(:id mine)]} (get (second (last @*notices*)) thread))))
    (testing "another account's Thread or tag is simply unknown"
      (is (= :session_not_found
             (error-code #(tag/set-session-tags! *db* "u" foreign [(:id mine)] options))))
      (is (= :tag_not_found
             (error-code #(tag/set-session-tags! *db* "u" thread [(:id theirs)] options))))
      (is (= :session_not_found
             (error-code #(tag/set-session-tags! *db* "u" "no-such-thread" [] options)))))
    (testing "a set is replaced, and duplicate or oversized input is refused"
      (is (= [] (:tag-ids (tag/set-session-tags! *db* "u" thread [] options))))
      (is (= :invalid_tag
             (error-code #(tag/set-session-tags! *db* "u" thread [(:id mine) (:id mine)] options))))
      (is (= :invalid_tag
             (error-code #(tag/set-session-tags! *db* "u" thread (repeat 20 1) options))))
      (let [many (mapv #(str "tag-" %) (range 21))]
        (is (= :tag_limit_reached
               (error-code #(tag/set-session-tags! *db* "u" thread many options))))))))

(deftest tag-limits-and-deletion
  (let [thread (thread! "t1" "u")
        a (tag! "u" "a")
        b (tag! "u" "b")]
    (testing "an account stops at its vocabulary limit"
      (doseq [n (range 1 199)]
        (tag! "u" (str "filler-" n)))
      (is (= tag/max-tags-per-account (count (tag/catalog *db* "u"))))
      (is (= :tag_limit_reached (error-code #(tag! "u" "one-too-many")))))
    (testing "deleting a tag erases its membership and republishes affected Threads"
      (tag/set-session-tags! *db* "u" thread [(:id a) (:id b)] options)
      (reset! *notices* [])
      (is (= {:deleted true :thread-ids [thread]}
             (tag/delete! *db* "u" (:id a) options)))
      (is (= {:tags [(:id b)]} (get (second (first @*notices*)) thread)))
      (is (= #{"b"} (into #{} (remove #(str/starts-with? % "filler-"))
                          (map :name (tag/catalog *db* "u")))))
      (is (= :tag_not_found (error-code #(tag/delete! *db* "u" (:id a) options))))
      (is (= :tag_not_found (error-code #(tag/delete! *db* "v" (:id b) options)))))))

(deftest summaries-attach-tags-and-deletion-erases-them
  (let [thread (thread! "t1" "u")
        later (tag! "u" "later")
        earlier (tag! "u" "earlier")]
    (tag/set-session-tags! *db* "u" thread [(:id later) (:id earlier)] options)
    (testing "a summary row carries its tag ids in vocabulary order"
      (is (= [(:id earlier) (:id later)]
             (:tags (get (store/summaries *db* "u") thread)))))
    (testing "the administrator read resolves names because it spans accounts"
      (is (= [{:id (:id earlier) :name "earlier" :color (:color earlier)}
              {:id (:id later) :name "later" :color (:color later)}]
             (:tags (first (filter #(= thread (:id %)) (store/all-summaries *db*)))))))
    (testing "a hard delete erases the Thread's assignments with its history"
      (store/delete! *db* "u" thread options)
      (is (empty? (tag/session-tag-ids-by-user *db* "u"))))))

(deftest an-index-reader-sees-tags-through-snapshots-and-patches
  (let [service (sessions/service *db* (constantly {}) {:clock (constantly 1000)})
        queue (LinkedBlockingQueue.)
        cancel ((m/reduce (fn [_ value] (.offer queue value)) nil
                 ((:index-signal-for service) "u"))
                (fn [_]) (fn [_]))]
    (try
      (let [snapshot (.poll queue 3 TimeUnit/SECONDS)
            thread ((:create! service) "t1" {:user-id "u" :agent-id "agent"
                                             :runner-id "runner" :workdir "/workspace"})
            created (.poll queue 3 TimeUnit/SECONDS)
            hidden (tag! "u" "hidden")
            shown (tag! "u" "shown")]
        (is (= :snapshot (:kind snapshot)))
        (is (= [] (:tags (get-in created [:sessions "t1"])))
            "a new Thread row says it carries no tags")
        ((:set-thread-tags! service) "u" thread [(:id shown) (:id hidden)])
        (let [patch (.poll queue 3 TimeUnit/SECONDS)]
          (is (= :delta (:kind patch)))
          (is (= {:tags [(:id hidden) (:id shown)]} (get-in patch [:sessions thread]))))
        ((:delete-tag! service) "u" (:id shown))
        (let [patch (.poll queue 3 TimeUnit/SECONDS)]
          (is (= {:tags [(:id hidden)]} (get-in patch [:sessions thread])))))
      (finally (cancel)))))

(deftest a-fork-inherits-the-parents-tags
  (let [thread (thread! "t1" "u")
        alpha (tag! "u" "alpha")
        beta (tag! "u" "beta")
        commit! (fn [event] (store/commit! *db* thread event options))]
    (tag/set-session-tags! *db* "u" thread [(:id beta) (:id alpha)] options)
    (commit! {:kind :input/queued :messages [{:text "first"}]})
    (commit! {:kind :turn/started :turn 0 :messages [{:text "first"}]})
    (commit! {:kind :round/started :turn 0 :round 0})
    (commit! {:kind :round/completed :turn 0 :round 0
              :result {:text "Answer" :model "fixture" :content [{"text" "Answer"}]
                       :stop-reason "Complete" :tool-calls []}})
    (commit! {:kind :turn/completed :turn 0 :answer "Answer"})
    (reset! *notices* [])
    (store/fork! *db* "u" thread "child" {:turn-id 0 :round-id 0 :mode :regenerate} options)
    (testing "the child continues the same work, so it shares the vocabulary"
      (is (= [(:id alpha) (:id beta)]
             (:tags (get (store/summaries *db* "u") "child")))))
    (testing "its row patch already carries the inherited set"
      (is (= [(:id alpha) (:id beta)]
             (:tags (get (second (last @*notices*)) "child")))))))
