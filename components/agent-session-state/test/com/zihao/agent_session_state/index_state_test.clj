(ns com.zihao.agent-session-state.index-state-test
  "The row-patch algebra shared by the session index and the runner catalogue."
  (:require [clojure.test :refer [deftest is testing]]
            [com.zihao.agent-session-state.interface :as state]))

(deftest row-patch-composition-is-associative
  (let [patches [{} {"s" {:id "s" :title "One"}} {"s" {:title nil}}
                 {"s" {:archived? true}} {"s" nil} {"other" {:id "other"}}]]
    (doseq [a patches b patches c patches]
      (is (= (state/combine-rows (state/combine-rows a b) c)
             (state/combine-rows a (state/combine-rows b c)))))
    (is (= {"s" {:id "s" :title nil}}
           (state/ingest-rows {"s" {:id "s" :title "Old"} "x" {:id "x"}}
                              :sessions
                              {:kind :delta :sessions {"s" {:title nil} "x" nil}})))))

(deftest ingest-folds-one-reader-per-payload
  ;; The Server publishes the same patch shape for both row streams, so one
  ;; rule has to serve them; the payload key says which row map it is.
  (testing "a delta patches fields and drops tombstoned rows"
    (is (= {"a" {:id "a" :title "New"}}
           (state/ingest-rows {"a" {:id "a" :title "Old"} "gone" {:id "gone"}}
                              :sessions
                              {:kind :delta :sessions {"a" {:title "New"}
                                                       "gone" nil}}))))
  (testing "the runner catalogue folds under its own payload key"
    (is (= {"r" {:id "r" :online? true}}
           (state/ingest-rows {"r" {:id "r"}}
                              :runners
                              {:kind :delta :runners {"r" {:online? true}}}))))
  (testing "a snapshot replaces the reader's rows instead of merging them"
    (is (= {"b" {:id "b"}}
           (state/ingest-rows {"a" {:id "a"}}
                              :runners
                              {:kind :snapshot :runners {"b" {:id "b"}}})))))
