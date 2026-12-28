(ns com.zihao.agent-memory.store-test
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.test :refer [deftest is use-fixtures]]
            [com.zihao.agent-memory.api :as api]
            [com.zihao.agent-memory.store :as store]
            [datalevin.core :as d])
  (:import (java.nio.file Files)
           (java.nio.file.attribute FileAttribute)))

(def ^:dynamic *root* nil)

(use-fixtures :each
  (fn [test-fn]
    (binding [*root* (.toFile (Files/createTempDirectory "memory" (make-array FileAttribute 0)))]
      (try (test-fn)
           (finally (run! io/delete-file (reverse (file-seq *root*))))))))

(defmacro ^{:clj-kondo/lint-as 'clojure.core/let} with-store [[conn account] & body]
  `(let [~conn (store/open! *root* ~account)]
     (try ~@body (finally (store/close! ~conn)))))

(deftest interrupted-bootstrap
  (with-redefs [io/resource (fn [_] (throw (ex-info "Interrupted" {})))]
    (is (thrown? Exception (store/open! *root* "one"))))
  (with-store [conn "one"]
    (is (seq (store/pinned conn)))))

(deftest bootstrap-and-isolation
  (with-store [conn "./other"]
    (is (seq (store/pinned conn)))
    (d/transact! conn (mapv #(vector :db/retractEntity (:e %))
                            (d/datoms @conn :ave :memory/pinned? true))))
  (with-store [conn "other"]
    (is (seq (store/pinned conn))))
  (with-redefs [io/resource (constantly nil)]
    (with-store [conn "./other"]
      (is (empty? (store/pinned conn))))))

(deftest searchable-with-sources
  (let [location {:thread-id "abc" :turn 2}]
    (with-store [conn "one"]
      (d/transact! conn [{:memory/content "coriander seeds" :memory/sources [location]}]))
    (with-store [conn "one"]
      (let [[hit] (store/search conn "coriander")]
        (is (= "coriander seeds" (:memory/content hit)))
        (is (= [location] (:memory/sources (d/pull @conn [:memory/sources] (:db/id hit)))))))
    (with-store [conn "two"]
      (is (empty? (store/search conn "coriander"))))))

(deftest migrate-and-maintain-chinese-index
  (let [dir (#'store/account-dir *root* "one")
        old (d/get-conn dir {:memory.store/initialized? {:db/valueType :db.type/boolean}
                              :memory/content {:db/valueType :db.type/string :db/fulltext true}})
        text "蓝色风铃挂在窗前。"
        eid (try
              (d/transact! old [{:memory.store/initialized? true} {:memory/content text}])
              (is (empty? (store/search old "风铃")))
              (:e (first (d/datoms @old :ave :memory/content)))
              (finally (d/close old)))]
    (with-store [conn "one"]
      (is (= [{:db/id eid :memory/content text}] (store/search conn "风铃"))))
    (with-store [conn "one"]
      (is (= [[eid]] (vec ((get (api/operations conn {}) "q")
                           '[:find ?e :where [(fulltext $ "风铃") [[?e _ ?s]]]]))))
      (d/transact! conn [{:db/id eid :memory/content "用Clojure开发记忆系统"}])
      (is (empty? (store/search conn "风铃")))
      (doseq [term ["clojure" "记忆" "记忆系统"]]
        (is (= [eid] (mapv :db/id (store/search conn term)))))
      (d/transact! conn [[:db/retractEntity eid]])
      (is (empty? (store/search conn "记忆"))))))

(deftest closed-additive-schema
  (with-store [conn "one"]
    (is (thrown? Exception (d/transact! conn [{:note/rank 5}])))
    (is (thrown? Exception (d/transact! conn [{:memory/content 5}])))
    (doseq [attrs [{:memory/content {:db/valueType :db.type/long}}
                   {:note/rank {:db/valueType :db.type/long :db/aid 1}}
                   {:db/extra {:db/valueType :db.type/long}}]]
      (is (thrown? Exception (store/extend! conn attrs))))
    (store/extend! conn {:note/rank {:db/valueType :db.type/long}})
    (d/transact! conn [{:note/rank 5}]))
  (with-store [conn "one"]
    (is (= 5 (:v (first (d/datoms @conn :ave :note/rank)))))))

(deftest protected-bootstrap
  (with-store [conn "one"]
    (let [marker (:e (first (d/datoms @conn :ave :memory.store/initialized? true)))
          write! (get (api/operations conn {}) "transact!")]
      (doseq [op [{:db/id marker :memory/content "changed"}
                  {:memory.store/initialized? true}
                  [:db/retract marker :memory/content "changed"]
                  [:db/retractEntity marker]]]
        (is (thrown? clojure.lang.ExceptionInfo (write! [op])))))))

(deftest programmable-queries
  (with-store [conn "one"]
    (let [q (get (api/operations conn {}) "q")]
      (d/transact! conn (mapv #(hash-map :memory/content (str "bluebell 蓝色风铃 " %)
                                         :memory/tags :example) (range 105)))
      (is (= 100 (count (q '[:find ?e :where [?e :memory/tags :example]]))))
      (is (= [[105]] (vec (q '[:find (count ?e) :in $ ?p :where
                               [?e :memory/content ?s] [(like ?s ?p)]
                               (not [?e :memory/pinned? true])] "%风铃%"))))
      (is (= [[{:memory/content "bluebell 蓝色风铃 1"}]]
             (vec (q '[:find (pull ?e [:memory/content]) :where
                       (or [?e :memory/tags :example] [?e :memory/tags :other])
                       [?e :memory/content ?s] [(like ?s "% 1")]
                       [(count ?s) ?n] [(> ?n 3)]]))))
      (is (seq (q '[:find ?e :in $ ?text :where
                    [(fulltext $ ?text) [[?e _ ?s]]]] "bluebell"))))))

(deftest query-authority
  (with-store [conn "one"]
    (let [ops (api/operations conn {})
          marker (:e (first (d/datoms @conn :ave :memory.store/initialized? true)))]
      (is (not (contains? ((ops "pull") '[*] marker) :memory.store/initialized?)))
      (doseq [query '[[:find ?e :where [?e :memory.store/initialized? true]]
                       [:find (pull ?e [:memory.store/initialized?]) :where [?e :memory/id _]]
                       [:find ?e :in $ $other :where [?e :memory/id _]]
                       [:find ?e :where [?e :memory/id _] :timeout 9999]
                       [:find ?e :where [?e :memory/id ?s] (not [(clojure.core/string? ?s)])]
                       [:find ?e :where [?e :memory/id ?s] [(q ?s)]]]]
        (is (thrown-with-msg? clojure.lang.ExceptionInfo #"Unsupported memory query"
                              ((ops "q") query)))))))

(deftest bounded-recall
  (with-store [conn "one"]
    (d/transact! conn (mapv (fn [i] {:memory/content (str "canopy " i (str/join (repeat 500 " green")))
                                     :memory/pinned? true}) (range 12)))
    (is (<= (count (store/pinned conn)) 4096))
    (let [hits (store/search conn "canopy")]
      (is (= 10 (count hits)))
      (is (every? #(<= (count (:memory/content %)) 1024) hits)))))