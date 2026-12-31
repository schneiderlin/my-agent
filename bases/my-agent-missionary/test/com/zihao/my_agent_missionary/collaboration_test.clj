(ns com.zihao.my-agent-missionary.collaboration-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.agent-collaboration.interface :as collaboration]
            [com.zihao.agent-db.interface :as db]
            [com.zihao.agent-inbox.interface.datalevin :as inbox]
            [com.zihao.agent-session.interface.datalevin :as sessions]
            [com.zihao.agent-thread-directory.interface :as directory]
            [com.zihao.my-agent-missionary.candidate :as candidate]
            [datalevin.core :as d])
  (:import [java.nio.file Files]))

(defn- with-store [f]
  (let [root (.toFile (Files/createTempDirectory "collaboration" (make-array java.nio.file.attribute.FileAttribute 0)))
        run (fn [g]
              (let [conn (db/open! root candidate/declarations candidate/migrations nil)]
                (try (g conn) (finally (db/close! conn)))))]
    (try
      (run #(d/transact! % [{:user/id "u" :user/active? true} {:user/id "v" :user/active? true}]))
      (f run)
      (finally (doseq [file (reverse (file-seq root))] (.delete file))))))

(deftest visible-without-execution
  (with-store
    (fn [run]
      (run (fn [conn]
             (d/with-transaction [tx conn]
               (directory/register! tx {:owner "u" :id "external" :title "Video" :provider :viewer :creation :ready}))))
      (run (fn [conn]
             (let [storage (sessions/storage conn nil)
                   readers {:viewer (fn [id _] (get {"external" "改成竖版，先别发布"} id))}]
               (is (= ["external"] (keys (collaboration/list @conn "u" (constantly true)))))
               (is (= "改成竖版，先别发布" (collaboration/read @conn "u" "video" (constantly true) readers {})))
               (is (thrown? Exception (collaboration/read @conn "v" "video" (constantly true) readers {})))
               (is (nil? ((:load storage) "external" true {})))
               (is (empty? ((:recoverable-ids storage))))
               (is (thrown? Exception (inbox/enqueue! conn "u" "external" "x" :agent :enqueue {:text "hello"})))
               (is (empty? (d/datoms @conn :ave :inbox/id)))))))))
