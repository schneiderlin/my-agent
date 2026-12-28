(ns com.zihao.agent-model.request-trace-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is]]
            [com.zihao.agent-model.request-trace :as trace]
            [next.jdbc :as jdbc]
            [next.jdbc.result-set :as rs])
  (:import [java.nio.file Files]))

(deftest restores-each-round-input-without-repeating-blocks
  (let [file (.toFile (Files/createTempFile "request-trace-" ".sqlite"
                       (make-array java.nio.file.attribute.FileAttribute 0)))
        path (.getPath file)
        db (trace/open! path)
        frame {:prompt "system" :model {:remote-model "example"}}
        a {:role :user :content ["keep"]}
        b {:role :assistant :content ["discard me"]}
        c {:role :assistant :content ["reuse me"]}
        d {:role :user :content ["replacement"]}]
    (try
      (doseq [[round request messages] [[0 "r0" [a b c]] [1 "r1" [a b c d]]
                                        [1 "r1-new" [a d c]] [2 "r2" [c a d]]]]
        (trace/record! db {:owner "owner" :session "thread" :turn 3 :round round
                          :request request :messages messages :frame frame}))
      (let [reopened (trace/open! path)]
        (is (= [{:request-id "r1" :frame frame :messages [a b c d]}
                {:request-id "r1-new" :frame frame :messages [a d c]}]
               (trace/read-round reopened "owner" "thread" 3 1)))
        (is (= [[c a d]] (mapv :messages (trace/read-round reopened "owner" "thread" 3 2))))
        (is (= [] (trace/read-round reopened "someone-else" "thread" 3 1)))
        (is (= 5 (:n (jdbc/execute-one! reopened ["SELECT count(*) AS n FROM request_blocks"]))))
        (is (= [0 3 1 0]
               (mapv :keep (jdbc/execute! reopened ["SELECT keep FROM request_inputs ORDER BY seq"]
                                         {:builder-fn rs/as-unqualified-lower-maps})))))
      (finally (io/delete-file file)))))
