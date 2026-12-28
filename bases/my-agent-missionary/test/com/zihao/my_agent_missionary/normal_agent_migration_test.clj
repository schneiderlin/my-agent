(ns com.zihao.my-agent-missionary.normal-agent-migration-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is]]
            [com.zihao.agent-session.store :as store]
            [com.zihao.my-agent-missionary.normal-agent-migration :as migration])
  (:import [java.nio.file Files]
           [java.nio.file.attribute FileAttribute]))

(deftest migrate-frozen-identities-without-replacing-the-definition
  (let [dir (.toFile (Files/createTempDirectory "normal-agent" (make-array FileAttribute 0)))]
    (try
      (let [db (store/open! (str (io/file dir "server.sqlite")))
            legacy {:id "coding" :prompt "coding" :tools [{:name "old-tool"}]}
            router {:id "router" :spawn-agent-id "coding"}]
        (doseq [[id agent] [["child" legacy] ["parent" router]]]
          (store/create! db id {:user-id "u" :agent-id (:id agent) :title "coding"
                                :config {:agent-definition agent :model-id "coding"}}))
        (dotimes [_ 2]
          (migration/migrate! db)
          (let [{:keys [metadata summary]} (store/metadata-for db "u" "child")
                parent (store/metadata-for db "u" "parent")]
            (is (= "normal" (:agent-id summary) (:agent-id metadata)))
            (is (= "coding" (:title summary) (get-in metadata [:config :model-id])))
            (is (= (assoc legacy :id "normal") (get-in metadata [:config :agent-definition])))
            (is (= (assoc router :spawn-agent-id "normal")
                   (get-in parent [:metadata :config :agent-definition]))))))
      (finally (doseq [file (reverse (file-seq dir))] (io/delete-file file))))))
