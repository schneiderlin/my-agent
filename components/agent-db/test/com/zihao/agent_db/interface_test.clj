(ns com.zihao.agent-db.interface-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is]]
            [com.zihao.agent-db.interface :as db]
            [datalevin.core :as d])
  (:import [java.nio.file Files]))

(deftest resume-a-rename-without-replaying-committed-work
  (let [root (.toFile (Files/createTempDirectory "agent-store" (make-array java.nio.file.attribute.FileAttribute 0)))
        text {:db/valueType :db.type/string}
        old [{:example/name text}]
        current [{:example/title text :example/note text}]
        rename {:rename {:example/name :example/title}}
        open #(db/open! root current % nil)]
    (try
      (is (thrown? Exception (db/schema (concat old old))))
      (db/close! (db/open! root old [] #(d/transact! % [{:example/name "first"}])))
      (is (thrown? Exception (open [])))
      (is (thrown? Exception (open [(assoc rename :transform (fn [_] [{:example/note 1}]))])))
      (let [conn (open [(assoc rename :transform
                               (fn [snapshot]
                                 (is (= 1 (:store/version (d/pull snapshot [:store/version] [:store/key :main]))))
                                 [{:example/note "saved"}]))])]
        (try
          (is (= #{["first"]} (d/q '[:find ?t :where [_ :example/title ?t]] @conn)))
          (is (thrown? Exception (d/transact! conn [{:example/unknown "other"}])))
          (finally (db/close! conn))))
      (is (thrown? Exception (open [])))
      (let [conn (open [(assoc rename :transform (fn [_] (throw (Exception. "replayed"))))])]
        (try (is (= #{["saved"]} (d/q '[:find ?n :where [_ :example/note ?n]] @conn)))
             (finally (db/close! conn))))
      (finally (doseq [f (reverse (file-seq root))] (io/delete-file f))))))
