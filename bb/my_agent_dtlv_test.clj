(ns my-agent-dtlv-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is run-tests]]
            [datalevin.core :as d]
            [my-agent-evidence :as evidence]
            [my-agent-dtlv :as sut]))

(deftest select-one-thread-and-bound-tool-output
  (let [threads [{:id "a100" :handle "demo-a" :title "Book search"}
                 {:id "b200" :handle "demo-b" :title "Book returns"}]]
    (is (= (first threads) (evidence/resolve-session threads "demo-a")))
    (is (= (second threads) (evidence/resolve-session threads "B2")))
    (is (= (first threads) (evidence/resolve-session threads "SEARCH")))
    (is (thrown? clojure.lang.ExceptionInfo (evidence/resolve-session threads "Book")))
    (is (= {:args [{:text "abc…(+2 chars)"}]}
           (evidence/clip {:args [{:text "abcde"}]} 3 0)))))

(deftest committed-evidence-on-private-copy
  (let [root (.toFile (java.nio.file.Files/createTempDirectory "agent-test-" (make-array java.nio.file.attribute.FileAttribute 0)))
        schema {:thread/id {:db/unique :db.unique/identity}
                :turn/thread {:db/valueType :db.type/ref}
                :round/turn {:db/valueType :db.type/ref}
                :call/round {:db/valueType :db.type/ref}
                :result/call {:db/valueType :db.type/ref :db/unique :db.unique/value}}]
    (try
      (spit (io/file root "server.sqlite") "not a store")
      (is (thrown? Exception (sut/with-snapshot root identity)))
      (is (not (.exists (io/file root "data.mdb"))))
      (io/delete-file (io/file root "server.sqlite"))
      (let [conn (d/create-conn (str root) schema {:wal? false})]
        (try
          (d/transact! conn [{:db/id -1 :thread/id "t" :thread/handle-key ["u" "example"]}
                             {:db/id -2 :turn/thread -1 :turn/number 4}
                             {:db/id -3 :round/turn -2 :round/number 3 :round/status :completed}
                             {:db/id -4 :call/round -3 :call/name "watch" :call/ordinal 0 :call/request {:args {:n 1}}}
                             {:result/call -4 :result/output {:kind "failed"}}])
          (let [bytes #(java.nio.file.Files/readAllBytes (.toPath (io/file root "data.mdb")))
                before (bytes)]
            (sut/with-snapshot root
              (fn [copy]
                (is (= [{:turn 4 :round 3 :name "watch" :args {:n 1} :result {:kind "failed"}}]
                       (sut/evidence copy ["tools" "example"] {:turn 4 :name "watch"})))
                (is (empty? (sut/evidence copy ["tools" "t"] {:turn 5})))
                (is (= {:turns 1 :rounds 1 :tool-results 1}
                       (:rows (first (sut/evidence copy ["session" "t"] {})))))))
            (is (java.util.Arrays/equals ^bytes before ^bytes (bytes))))
          (finally (d/close conn))))
      (finally (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(let [{:keys [fail error]} (run-tests)]
  (shutdown-agents)
  (when (pos? (+ fail error)) (System/exit 1)))
