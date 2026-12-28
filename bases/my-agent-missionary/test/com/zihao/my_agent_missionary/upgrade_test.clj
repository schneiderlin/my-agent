(ns com.zihao.my-agent-missionary.upgrade-test
  (:require [clojure.java.io :as io]
            [clojure.edn :as edn]
            [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [com.zihao.agent-account.interface :as account]
            [com.zihao.agent-inbox.interface.datalevin :as inbox]
            [com.zihao.agent-runner-server.interface :as runner]
            [com.zihao.agent-session.interface :as session]
            [missionary.core :as m]
            [com.zihao.my-agent-missionary.backup :as backup]
            [com.zihao.my-agent-missionary.candidate :as candidate]
            [com.zihao.my-agent-missionary.server :as server]
            [com.zihao.my-agent-missionary.upgrade :as upgrade]
            [datalevin.core :as d]
            [next.jdbc :as jdbc])
  (:import [java.nio.file Files]))

(deftest conversion-without-a-graph-directory
  (let [dir (.toFile (Files/createTempDirectory "no-graph" (make-array java.nio.file.attribute.FileAttribute 0)))
        src (io/file dir "legacy") host (server/open! {:data-dir src :origin "http://127.0.0.1:3466"})]
    (try
      (let [uid (try (:user_id (account/local-start! (:accounts host))) (finally ((:shutdown! host))))]
        (is (not (.exists (io/file src "server-users" uid "graph"))))
        (doseq [target ["without-users" "empty-users"]]
          (when (= target "empty-users") (.mkdirs (io/file src "server-users")))
          (let [result (candidate/convert! src (io/file dir target) {:generation (random-uuid) :program "fixture"})]
            (is (= [0 0] ((juxt :propositions :derivations) (get-in result [:manifest :graph]))))
            (is (empty? (:blockers result))))))
      (finally (doseq [f (reverse (file-seq dir))] (io/delete-file f))))))

(deftest offline-conversion-keeps-history-out-of-live-work
  (let [dir (.toFile (Files/createTempDirectory "offline-history" (make-array java.nio.file.attribute.FileAttribute 0)))
        src (io/file dir "legacy") target (io/file dir "new")
        host (server/open! {:data-dir src :origin "http://127.0.0.1:3466"})
        uid (try (:user_id (account/local-start! (:accounts host))) (finally ((:shutdown! host))))
        sql (jdbc/get-datasource {:dbtype "sqlite" :dbname (str (io/file src "server.sqlite"))})
        convert #(candidate/convert! src % {:generation (random-uuid) :program "fixture"})]
    (try
      (doseq [[id status] [["past" :cancelled] ["retry" :paused] ["question" :running]]]
        (jdbc/execute! sql ["INSERT INTO sessions VALUES (?,?,'{}',?)" id uid
                            (pr-str {:active? (not= status :cancelled) :turn 0 :round 0
                                     :state {:status (if (= status :cancelled) :waiting :running)}})])
        (jdbc/execute! sql ["INSERT INTO session_summaries VALUES (?,?,?)" id uid (pr-str {:id id :status status})])
        (jdbc/execute! sql ["INSERT INTO turns VALUES (?,0,?)" id
                            (pr-str (cond-> {:status status :user-messages []}
                                      (= id "past") (assoc :cancellation {:round-id 0 :unresolved-tools {"x" :unknown}})))]))
      (jdbc/execute! sql ["INSERT INTO agent_inbox (id,session_id,kind,delivery,message_edn)
                           VALUES ('old','past','human','steer','{:text \"before\"}')"])
      (jdbc/execute! sql ["INSERT INTO runner_deliveries VALUES ('call','{}',NULL,'pending')"])
      (is (= {:thread 1 :delivery 1} (:blockers (convert (io/file dir "busy")))))
      (jdbc/execute! sql ["UPDATE runner_deliveries SET phase='done', result_edn='{}'"])
      (jdbc/execute! sql ["INSERT INTO rounds VALUES ('question',0,0,?)"
                          (pr-str {:status :completed :result {:text "" :stop-reason "ToolUse"
                                                               :tool-calls [{:id "q" :name "ask_user_question"}]}})])
      (is (empty? (:blockers (convert target))))
      (let [{:keys [conn db shutdown!]} (candidate/open! {:target target})]
        (try
          (is (= :unknown (get-in (session/load-session db "past") [:state :turns 0 :cancellation :unresolved-tools "x"])))
          (is (= {:inbox/consumed? false :inbox/payload {:text "before"}}
                 (d/pull @conn [:inbox/consumed? :inbox/payload] [:inbox/id "old"])))
          (is (not (some #{"past"} (session/recoverable-ids db))))
          (inbox/admit-human! conn uid "past" "new" {:text "after"})
          (is (= ["new"] (mapv :id (inbox/pending @conn "past"))))
          (finally (shutdown!))))
      (finally (doseq [f (reverse (file-seq dir))] (io/delete-file f))))))

(deftest whole-instance-cutover
  (let [dir (.toFile (Files/createTempDirectory "switch-drill" (make-array java.nio.file.attribute.FileAttribute 0)))
        root (io/file dir "server") program (doto (io/file dir "program") .mkdir) next (doto (io/file dir "next") .mkdir)
        origin "http://127.0.0.1:3466" old-config {:data-dir root :origin origin}
        switch (assoc old-config :program-dir program :next-program next)
        old (server/open! old-config)]
    (try
      (spit (io/file program "build") "old") (spit (io/file next "build") "new")
      (let [{:keys [user_id runner_id]} (try (is (thrown? Exception (upgrade/convert! switch)))
                                              (account/local-start! (:accounts old)) (finally ((:shutdown! old))))]
        (.mkdirs (io/file root "server-users"))
        (spit (io/file root "independent") "keep")
        (let [broken (io/file root "server-users" user_id "graph" "coverage.jsonl")]
          (io/make-parents broken) (spit broken "invalid")
          (is (thrown? Exception (upgrade/convert! switch)))
          (is (thrown? Exception (server/open! old-config)))
          (is (= :legacy (upgrade/recover! switch)))
          (io/delete-file broken))
        (with-open [file (java.io.RandomAccessFile. (io/file root "desktop.lock") "rw")
                    _lock (.lock (.getChannel file))]
          (is (thrown? Exception (upgrade/convert! switch))))
        (let [move @#'upgrade/move!]
          (doseq [boundary ["previous" "committed.edn"]]
            (with-redefs-fn {#'upgrade/move! (fn [src dst]
                                               (if (= boundary (.getName dst)) (throw (ex-info "power loss" {})) (move src dst)))}
              #(is (thrown-with-msg? Exception #"power loss" (upgrade/convert! switch))))
            (is (= "new" (slurp (io/file program "build"))))
            (is (= :legacy (upgrade/recover! switch)))
            (is (= "old" (slurp (io/file program "build"))))))
        (let [{:keys [generation]} (upgrade/convert! switch)
              config (assoc switch :store :datalevin :generation generation
                             :title-task-for (fn [_ _] (m/sp "Generated"))
                             :model-options-for (fn [_ _] {:round-task (fn [_ _] (m/sp {:model "fixture" :text "answer"
                                                                                         :stop-reason "Complete" :tool-calls []}))}))]
          (is (= :new-only (upgrade/recover! switch)))
          (io/delete-file (io/file dir "server.cutover" "released.edn"))
          (is (thrown? Exception (server/open! config)))
          (is (= :new-only (upgrade/recover! switch)))
          (is (thrown? Exception (server/open! old-config)))
          (is (thrown? Exception (server/open! (assoc config :generation (random-uuid)))))
          (is (= "keep" (slurp (io/file root "independent"))))
          (let [{:keys [accounts local-start! runners catalogue handler db shutdown! conn]} (server/open! config)
                sid (try
                      (let [local (local-start!) token (:token ((:complete-handoff! accounts) (:handoff_ticket local)))
                            fetch (fn [path]
                                    (let [result (promise)]
                                      (handler {:uri path :request-method :get :headers {"cookie" (str "server-session=" token)}}
                                               #(deliver result %) #(deliver result %))
                                      (let [{:keys [status body]} (deref result 3000 nil)]
                                        (is (= 200 status)) (json/read-str body :key-fn keyword))))
                            post (fn [path data]
                                   (let [result (promise)]
                                     (handler {:uri (str "/api/" path) :request-method :post :body (json/write-str data)
                                               :headers {"cookie" (str "server-session=" token) "origin" origin "content-type" "application/json"}}
                                              #(deliver result %) #(deliver result %))
                                     (let [{:keys [status body]} (deref result 3000 nil)]
                                       (is (#{200 201 202} status)) (json/read-str body :key-fn keyword))))
                            provider (post "providers" {:name "local" :protocol "openai-responses" :api_key "test"
                                                        :base_url "https://example.invalid" :initial_model {:name "first" :remote_model "m"
                                                        :context_window 128000 :max_output_tokens 1024 :supports_images true}})]
                        (is (true? (:runner_plugins (fetch "/api/runtime"))))
                        (is (= [] (:plugins (fetch "/api/plugins"))))
                        (is (= runner_id (:runner_id ((:runner-identity accounts) (:token local)))))
                        (let [mobile #(account/local-tailnet-session! accounts (:token local) "guest")
                              guest (mobile) uid (:user_id guest)]
                          (is (not= uid user_id))
                          (is (= uid (:user_id (mobile))))
                          (is (thrown? Exception (account/admin-accounts accounts uid)))
                          (d/transact! conn [{:user/id "admin" :user/role :admin :user/active? true :user/created-at 0}])
                          (is (= 3 (count (account/admin-accounts accounts "admin"))))
                          (account/set-active! accounts "admin" uid false)
                          (is (nil? (account/browser-identity accounts (:token guest))))
                          (is (thrown? Exception (mobile)))
                          (account/set-active! accounts "admin" uid true)
                          (is (nil? (account/browser-identity accounts (:token guest)))))
                        (let [device (account/device-start! accounts "another")
                              mail (atom nil) auth (assoc accounts :send! #(reset! mail (:url %))
                                                         :github-identity! (constantly 4312) :client-id "fixture")]
                          (d/transact! conn [{:identity/kind :email :identity/value "local@example.invalid" :identity/user [:user/id user_id]}
                                             {:identity/kind :github :identity/value "4312" :identity/user [:user/id user_id]}])
                          (account/request-magic! auth "local@example.invalid" "/")
                          (let [ticket (last (str/split @mail #"token="))]
                            (is (= user_id (:user_id (account/confirm-magic! auth ticket))))
                            (is (thrown? Exception (account/confirm-magic! auth ticket))))
                          (let [{:keys [state browser]} (account/oauth-begin! auth "/")]
                            (is (= user_id (:user_id (account/oauth-callback! auth state browser "fixture")))))
                          (is (= :pending (account/device-code-state accounts (:user_code device))))
                          (account/device-approve! accounts user_id (:user_code device))
                          (let [credential (account/device-poll! accounts (:device_code device))
                                code (:grant_code (account/desktop-session-start! accounts (:token credential)))]
                            (is (thrown? Exception (account/desktop-session-confirm! accounts "another" code)))
                            (account/desktop-session-confirm! accounts user_id code)
                            (is (string? (:handoff_ticket (account/desktop-session-poll! accounts code))))
                            (is (thrown? Exception (account/desktop-session-poll! accounts code)))
                            (account/revoke! accounts "admin" :runner user_id (:id credential))
                            (is (nil? (account/runner-identity accounts (:token credential))))))
                        (runner/register! runners runner_id {:token (Object.) :request-task (fn [_] (m/sp {:state :ok :skills []}))})
                        ((:report! ((:for-user catalogue) user_id)) runner_id {:directories ["/fixture"]})
                        (let [id (:session_id (post "sessions" {:runner_id runner_id :workdir "/fixture" :model_id (get-in provider [:models 0 :id])}))]
                          (post (str "sessions/" id "/messages") {:text "fixture"})
                          (loop [n 100]
                            (when (and (pos? n) (not= "Generated" (get-in (session/read-progress db id) [:summary :title])))
                              (Thread/sleep 20) (recur (dec n)))) id))
                      (finally (shutdown!)))
                host (server/open! config)]
            (try (is (= "answer" (get-in (session/load-session (:db host) sid) [:state :turns 0 :answer])))
                 (is (= "Generated" (get-in (session/read-progress (:db host) sid) [:summary :title])))
                 (finally ((:shutdown! host))))
            (let [prepared (io/file dir "server.cutover" "prepared.edn")
                  release (io/file dir "server.cutover" "released.edn")
                  record (edn/read-string (slurp prepared))
                  wrong (assoc-in record [:binding :generation] (random-uuid))
                  check! (fn []
                           (is (= :maintenance (try ((:shutdown! (server/open! config)))
                                                    (catch Exception e (:code (ex-data e))))))
                           (is (= :maintenance (try (upgrade/recover! switch)
                                                    (catch Exception e (:code (ex-data e)))))))
                  bind! (fn [binding]
                          (let [{:keys [conn shutdown!]} (candidate/open! {:target root})]
                            (try
                              (let [manifest (:store/import-manifest (d/entity @conn [:store/key :main]))]
                                (d/transact! conn [{:store/key :main :store/import-manifest
                                                    (if binding (assoc manifest :binding binding) (dissoc manifest :binding))}]))
                              (finally (shutdown!)))))]
              (doseq [invalid [wrong (assoc record :path (str next)) nil]]
                (if invalid (spit prepared (pr-str invalid)) (io/delete-file prepared))
                (check!))
              (spit prepared (pr-str record))
              (is (= :maintenance (try (upgrade/recover! (assoc switch :generation (random-uuid)))
                                       (catch Exception e (:code (ex-data e))))))
              (doseq [binding [nil (:binding wrong)]] (bind! binding) (check!))
              (io/delete-file release)
              (check!)
              (is (not (.exists release)))
              (bind! (:binding record))
              (is (= :new-only (upgrade/recover! switch)))
              (let [reopened (server/open! config)]
                (try (is (= "answer" (get-in (session/load-session (:db reopened) sid) [:state :turns 0 :answer])))
                     (finally ((:shutdown! reopened))))))
            (spit (io/file program "build") "corrupt")
            (is (thrown? Exception (server/open! config)))
            (is (thrown? Exception (upgrade/recover! switch)))
            (spit (io/file program "build") "new")
            (doseq [marker ["committed.edn" "released.edn"]]
              (io/delete-file (io/file dir "server.cutover" marker))
              (is (= :maintenance (try (upgrade/recover! switch) (catch Exception e (:code (ex-data e)))))))
            (is (= "new" (slurp (io/file program "build"))))
            (is (not (.exists (io/file root "server.sqlite"))))
            (is (thrown? Exception (server/open! old-config)))
            (is (thrown? Exception (server/open! config)))
            (let [store (candidate/open! {:target root})]
              (try (is (= "answer" (get-in (session/load-session (:db store) sid) [:state :turns 0 :answer])))
                   (finally ((:shutdown! store))))))))
      (finally (doseq [f (reverse (file-seq dir))] (io/delete-file f))))))

(deftest source-change-invalidates-rehearsal
  (let [dir (.toFile (Files/createTempDirectory "offline-drill" (make-array java.nio.file.attribute.FileAttribute 0)))
        src (doto (io/file dir "source") .mkdir) dest (doto (io/file dir "work") .mkdir)
        log (io/file src "server.sqlite-wal")]
    (try
      (spit log "before")
      (is (thrown-with-msg? Exception #"Source changed"
            (upgrade/rehearse! src dest (fn [_ staging] (.mkdir staging) (spit log "after!")))))
      (is (not (.exists (io/file dest "candidate"))))
      (is (= "before" (slurp (io/file dest "backup" "server.sqlite-wal"))))
      (is (thrown? Exception (upgrade/rehearse! src dest (fn [_ _] nil))))
      (finally (doseq [f (reverse (file-seq dir))] (io/delete-file f))))))

(deftest interrupted-import-must-not-overwrite-a-converted-instance
  (let [root (.toFile (Files/createTempDirectory "import-drill" (make-array java.nio.file.attribute.FileAttribute 0)))
        pending (doto (io/file root "import-pending") .mkdir)
        wal (io/file root "server.sqlite-wal") db (io/file root "server.sqlite")
        archive (io/file root "account.mabackup")]
    (try
      (spit wal "current log") (spit db "current")
      (spit (io/file pending "server.sqlite") "old") (spit (io/file pending "models.sqlite") "models")
      (doseq [name ["data.mdb" "VERSION" "datalevin-only.edn"]]
        (let [marker (io/file root name)]
          (spit marker "broken")
          (doseq [op [#(backup/recover! root) #(backup/accept! root)
                      #(backup/import! root archive) #(backup/export! root "u" archive)]]
            (is (thrown-with-msg? Exception #"Cannot start SQLite" (op))))
          (is (= ["current log" "current"] (mapv slurp [wal db])))
          (io/delete-file marker)))
      (backup/recover! root)
      (is (= "old" (slurp db)))
      (is (not (.exists wal)))
      (finally (doseq [f (reverse (file-seq root))] (io/delete-file f))))))

(deftest no-sqlite-fallback-after-release
  (let [root (.toFile (Files/createTempDirectory "release-drill" (make-array java.nio.file.attribute.FileAttribute 0)))
        generation (random-uuid) marker (io/file root "datalevin-only.edn")
        probe #(upgrade/recovery root :datalevin generation)
        legacy #(server/open! {:data-dir root})]
    (try
      (is (= :legacy (upgrade/recovery root :sqlite nil)))
      (is (= :verify (probe)))
      ((:shutdown! (candidate/open! {:target root})))
      (is (thrown-with-msg? Exception #"Cannot start SQLite" (legacy)))
      (spit marker "{:store")
      (is (= :maintenance (probe)))
      (spit marker (pr-str {:store :datalevin :generation generation}))
      (is (= :maintenance (upgrade/recovery root :datalevin (random-uuid))))
      (is (= :new-only (probe)))
      (let [{:keys [conn shutdown!]} (candidate/open! {:target root})]
        (try (d/transact! conn [{:user/id "after-release" :user/active? true}]) (finally (shutdown!))))
      (is (thrown-with-msg? Exception #"Cannot start SQLite" (legacy)))
      (is (not (.exists (io/file root "server.sqlite"))))
      (let [{:keys [conn shutdown!]} (candidate/open! {:target root})]
        (try (is (:user/active? (d/entity @conn [:user/id "after-release"]))) (finally (shutdown!))))
      (finally (doseq [f (reverse (file-seq root))] (io/delete-file f))))))
