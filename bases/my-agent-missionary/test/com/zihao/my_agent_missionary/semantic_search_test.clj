(ns com.zihao.my-agent-missionary.semantic-search-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is]]
            [com.zihao.my-agent-missionary.candidate :as candidate]
            [com.zihao.my-agent-missionary.semantic-search :as semantic]
            [datalevin.core :as d])
  (:import [java.nio.file Files]))

(deftest utf16-ranges
  (let [s (str (apply str (repeat 383 "a")) "💡b")]
    (is (= [[0 383] [383 386]] (semantic/chunks s count)))
    (is (empty? (semantic/chunks "继续" count)))
    (doseq [text ["继续？" "A" "FSRS" "`x`"]]
      (is (= [[0 (count text)]] (semantic/chunks text count))))))

(deftest removing-indexed-targets
  (let [root (.toFile (Files/createTempDirectory "indexed-delete" (make-array java.nio.file.attribute.FileAttribute 0)))
        {:keys [conn db backfill! edit-graph! shutdown! search]}
        (candidate/open! {:target root :encoder {:generation "g" :token-count count :encode (constantly (repeat 384 1))}})
        storage (:sessions db) chunks #(count (d/datoms @conn :ave :chunk/generation))]
    (try
      (d/transact! conn [{:user/id "u" :user/active? true}])
      (doseq [sid ["truncate" "delete" "single"]]
        (d/transact! conn [{:thread/id sid :thread/owner [:user/id "u"] :thread/title sid :thread/kind :personal
                            :thread/control {:state {:status :waiting}}}])
        (when-not (= sid "single")
          (d/transact! conn [{:db/id "t" :turn/thread [:thread/id sid] :turn/number 0}
                             {:message/id (str sid "-q") :message/thread [:thread/id sid] :message/turn "t" :message/position 0 :message/role :user :message/content "question"}
                             {:message/id (str sid "-a") :message/thread [:thread/id sid] :message/turn "t" :message/position 1 :message/role :assistant :message/content "answer"}]))
        (backfill! "u" 10)
        (is (= (if (= sid "single") 1 3) (chunks)))
        (let [opts {:query sid} revision (:revision (search "u" opts))]
          (when (= sid "truncate")
            ((:truncate! storage) "u" sid 0 {:changed! (constantly nil)})
            (is (= 1 (chunks))))
          ((:delete! storage) "u" sid {})
          (let [page (search "u" (assoc opts :revision revision))]
            (is (= [] (:rows page)))
            (is (nil? (:coverage page))))
          (is (zero? (chunks)))))
      (edit-graph! "u" 1 [{:op :save :kind :concept :id "term" :title "term" :revision 0}
                           {:op :wording :kind :concept :id "term" :relation :alias :text "synonym"}])
      (is (= 2 (backfill! "u" 10)))
      (edit-graph! "u" 2 [{:op :delete-concept :id "term" :revision 1}])
      (is (zero? (chunks)))
      (finally (shutdown!) (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(deftest optional-personal-index
  (let [root (.toFile (Files/createTempDirectory "semantic" (make-array java.nio.file.attribute.FileAttribute 0)))
        effect (atom nil)
        encode (fn [s]
                 (when-let [f @effect] (reset! effect nil) (f))
                 (concat (if (#{"unrelated" "body" "renamed\nbody"} s) [0 2] [3 0]) (repeat 382 0) [1000]))
        open #(candidate/open! {:target root :encoder {:generation % :encode encode :token-count count}})
        opts {:query "recursion" :mode :tab}]
    (try
      (let [{:keys [shutdown! conn search backfill!]} (open "v1")]
        (try
          (d/transact! conn [{:db/id "u" :user/id "u" :user/active? true} {:db/id "v" :user/id "v" :user/active? true}
                             {:thread/id "literal" :thread/owner "u" :thread/kind :personal :thread/title "recursion"}
                             {:thread/id "translated" :thread/owner "u" :thread/kind :personal :thread/title "递归"}
                             {:thread/id "foreign" :thread/owner "v" :thread/kind :personal :thread/title "递归"}
                             {:thread/id "other" :thread/owner "u" :thread/kind :personal :thread/title "unrelated"}])
          (let [prior (assoc opts :revision (:revision (search "u" opts)))]
            (is (= 3 (backfill! "u" 8)))
            (is (nil? (:coverage (search "u" prior))))
            (is (= {:status :ready :rows []} (select-keys (search "u" (assoc prior :offset 1)) [:status :rows]))))
          (is (= {:ready 0 :total 1} (:coverage (search "v" opts))))
          (is (nil? (:coverage (search "u" (assoc opts :mode :quick)))))
          (is (= 1 (backfill! "v" 8)))
          (is (= ["literal" "translated"] (mapv :id (:rows (search "u" opts)))))
          (is (= ["literal"] (mapv :id (:rows (search "u" (assoc opts :mode :quick))))))
          (is (= [1536 [0 0 -128 63]]
                 (let [v (:chunk/vector (d/entity @conn [:chunk/key [(d/entid @conn [:thread/id "translated"]) :title 0 "v1"]]))]
                   [(count v) (vec (take 4 v))])))
          (d/transact! conn [[:db/add [:thread/id "translated"] :thread/title "changed"]])
          (is (= ["literal"] (mapv :id (:rows (search "u" opts)))))
          (reset! effect #(d/transact! conn [[:db/retractEntity [:thread/id "translated"]]]))
          (is (nil? (backfill! "u" 8)))
          (d/transact! conn [{:item/id "one" :item/owner [:user/id "u"] :item/title "unrelated" :item/description "body"}])
          (let [items #(search "u" (assoc opts :types #{:item}))]
            (is (= 2 (backfill! "u" 8)))
            (is (= ["body"] (mapv :text (:rows (items)))))
            (d/transact! conn [[:db/add [:item/id "one"] :item/title "renamed"]])
            (is (= {:ready 0 :total 2} (:coverage (items))))
            (is (empty? (:rows (items)))))
          (finally (shutdown!))))
      (let [paused (atom true) updates (java.util.concurrent.LinkedBlockingQueue.)
            take-count #(.poll updates 3 java.util.concurrent.TimeUnit/SECONDS)
            {:keys [shutdown! conn search remove-encoder!]}
            (candidate/open! {:target root :encoder {:generation "v2" :index-user "u" :paused? #(deref paused)
                                                     :encode encode :token-count count :on-error #(.offer updates %)}})]
        (try (is (empty? (:rows (search "v" opts))))
             (d/listen! conn ::indexed
               (fn [{:keys [db-after tx-data]}]
                 (when (some #(= :chunk/vector (:a %)) tx-data)
                   (.offer updates (count (d/datoms db-after :ave :chunk/generation "v2"))))))
             (d/transact! conn [{:thread/id "fresh" :thread/owner [:user/id "u"] :thread/kind :personal :thread/title "new"}])
             (is (= 1 (take-count)))
             (reset! paused false)
             (is (= 5 (take-count)))
             ;; listen! observes the inner transaction before the outer connection publishes it.
             (is (= 5 (d/with-transaction [tx conn] (count (d/datoms @tx :ave :chunk/generation "v2")))))
             (is (= {:ready 5 :total 5} (:coverage (search "u" opts))))
             (is (= {:ready 0 :total 1} (:coverage (search "v" opts))))
             (remove-encoder!)
             (is (empty? (d/datoms @conn :ave :chunk/generation)))
             (finally (shutdown!))))
      (let [{:keys [shutdown! search]} (candidate/open! {:target root})]
        (try (is (= ["literal"] (mapv :id (:rows (search "u" opts))))) (finally (shutdown!))))
      (finally (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(deftest foreground-preempts-between-segments
  (let [root (.toFile (Files/createTempDirectory "priority" (make-array java.nio.file.attribute.FileAttribute 0)))
        started (promise) resume (promise) split (atom nil) inputs (atom [])
        encode (fn [s]
                 (swap! inputs conj s)
                 (when (= 2 (count @inputs)) (deliver started true) (deref resume 5000 nil))
                 (repeat 384 1))
        {:keys [shutdown! conn search backfill!]}
        (candidate/open! {:target root :encoder {:generation "g" :encode encode
                                                :token-count (fn [s] (when-let [p @split] (deliver p true)) (count s))}})
        query (fn [s] (let [p (promise) _ (reset! split p)
                            result (future (search "u" {:mode :tab :query s}))]
                        (is (true? (deref p 2000 false))) result))]
    (try
      (d/transact! conn (into [{:db/id "u" :user/id "u" :user/active? true}]
                              (for [s ["one" "two" "three"]]
                                {:thread/id s :thread/title s :thread/kind :personal :thread/owner "u"})))
      (is (= 1 (backfill! "u" 1)))
      (let [batch (future (backfill! "u" 2))]
        (is (true? (deref started 2000 false)))
        (let [old (query "obsolete") latest (query "latest")]
          (is (= :ready (:status (search "u" {:mode :quick :query "one"}))))
          (deliver resume true)
          (is (= {:status :stale} (deref old 3000 nil)))
          (is (= :ready (:status (deref latest 3000 nil))))
          (is (= 2 (deref batch 3000 nil)))
          (is (= "latest" (nth @inputs 2 nil)))
          (is (not-any? #{"obsolete"} @inputs))))
      (finally (deliver resume true) (shutdown!)
               (doseq [f (reverse (file-seq root))] (io/delete-file f))))))
