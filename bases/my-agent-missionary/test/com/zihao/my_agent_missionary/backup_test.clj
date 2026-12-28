(ns com.zihao.my-agent-missionary.backup-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is]]
            [com.zihao.agent-account.interface :as accounts]
            [com.zihao.agent-model.model-provider :as models]
            [com.zihao.agent-session.store :as store]
            [com.zihao.agent-sqlite.interface :as sqlite]
            [com.zihao.my-agent-missionary.backup :as backup]
            [com.zihao.my-agent-missionary.graph-settings :as graph]
            [com.zihao.my-agent-missionary.media :as media]
            [com.zihao.my-agent-missionary.preferences :as preferences]
            [next.jdbc :as jdbc])
  (:import [java.nio.file Files]
           [java.nio.file.attribute FileAttribute]
           [java.util.zip ZipFile]))

(defn- profile [dir]
  (let [db (store/open! (str (io/file dir "server.sqlite")))
        catalogue (models/service (str (io/file dir "models.sqlite")))
        auth (accounts/open! {:db-path (str (io/file dir "accounts.sqlite")) :origin "http://127.0.0.1:3456"})]
    (doseq [schema ["agent_definitions.sql" "inbox_triggers.sql" "runner_deliveries.sql"]]
      (sqlite/ensure-schema! db schema))
    (media/service db)
    (graph/service db catalogue)
    (preferences/service db)
    {:db db :models catalogue :auth auth :identity (accounts/local-start! auth)}))

(deftest import-replaces-history-without-transferring-authority
  (let [root (.toFile (Files/createTempDirectory "backup" (make-array FileAttribute 0)))
        source (io/file root "source") target (io/file root "target")
        file (io/file root "迁移 1.mabackup")]
    (try
      (let [{:keys [db models identity]} (profile source)
            {local :identity dest :db catalogue :models auth :auth} (profile target)
            uid (:user_id identity) owner (:user_id local)
            provider {:name "Test" :protocol :openai-chat-completions :base-url "https://example.org/v1"}
            pid (:id (models/create-provider! models uid provider "test-key"))]
        (models/create-provider! models "someone-else" provider "never-export-this-key")
        (store/create! db "private" {:user-id "someone-else" :title "someone-elses-thread"})
        (store/create! db "thread" {:user-id uid :config {:user-id uid} :runner-id (:runner_id identity)
                                    :workdir "D:/test" :title "聊天"})
        (store/create! dest "previous" {:user-id owner :title "local"})
        (jdbc/execute! db ["INSERT INTO tool_results VALUES ('private',1,1,'call','never-export-this-tool')"])
        (backup/export! source uid file)
        (with-open [zip (ZipFile. file)]
          (let [payload (slurp (.getInputStream zip (first (enumeration-seq (.entries zip)))))]
            (is (not (re-find #"never-export|someone-else" payload)))
            (is (not (.contains payload (:token identity))))))
        (backup/import! target file)
        (is (= "test-key" (models/current-credential catalogue owner pid)))
        (let [{:keys [metadata summary]} (store/metadata-for dest owner "thread")]
          (is (= owner (get-in metadata [:config :user-id])))
          (is (= (:runner_id local) (:runner-id summary) (get-in metadata [:binding :runner-id])))
          (is (= "聊天" (:title summary))))
        ;; Simulate closing before Runner reconnects, then a successful retry.
        (backup/recover! target)
        (is (= "local" (get-in (store/metadata-for dest owner "previous") [:summary :title])))
        (is (empty? (models/list-providers catalogue owner)))
        (backup/import! target file)
        (backup/accept! target)
        (backup/recover! target)
        (is (= #{"thread"} (set (keys (store/summaries dest owner)))))
        (is (= (:runner_id local) (:runner_id (accounts/local-start! auth)))))
      (finally (doseq [f (reverse (file-seq root))] (io/delete-file f))))))
