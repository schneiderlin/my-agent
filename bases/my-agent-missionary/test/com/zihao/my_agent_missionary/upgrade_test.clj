(ns com.zihao.my-agent-missionary.upgrade-test
  (:require [clojure.java.io :as io]
            [clojure.data.json :as json]
            [clojure.string :as str]
            [clojure.test :refer [deftest is]]
            [com.zihao.agent-account.interface :as account]
            [com.zihao.agent-account.interface.datalevin :as auth]
            [com.zihao.agent-model.model-provider :as models]
            [com.zihao.agent-runner-server.interface :as runner]
            [com.zihao.agent-session.interface :as session]
            [com.zihao.agent-session.store :as legacy]
            [missionary.core :as m]
            [com.zihao.my-agent-missionary.backup :as backup]
            [com.zihao.my-agent-missionary.candidate :as candidate]
            [com.zihao.my-agent-missionary.desktop-store :as desktop]
            [com.zihao.my-agent-missionary.server :as server]
            [com.zihao.my-agent-missionary.upgrade :as upgrade]
            [datalevin.core :as d]
            [next.jdbc :as jdbc])
  (:import [java.nio.file Files]))

(deftest desktop-update-probes-an-independent-empty-profile
  (let [dir (.toFile (Files/createTempDirectory "desktop-probe" (make-array java.nio.file.attribute.FileAttribute 0)))
        root (doto (io/file dir "local/server") .mkdirs)]
    (try
      (is (thrown? Exception (desktop/probe! root)))
      (with-open [_ (upgrade/instance-lock! root)]
        (is (thrown? Exception (desktop/prepare! root nil))))
      (is (not (.exists (io/file root "datalevin-only.edn"))))
      (let [original (desktop/prepare! root nil)]
        (spit (io/file dir "desktop-update-probe.marker") "")
        (let [trial (desktop/probe! root)]
          (is (not= (:desktop-generation original) (:desktop-generation trial)))
          (is (= original (desktop/prepare! root nil)))
          (is (not-any? #(str/ends-with? (.getName %) ".sqlite") (file-seq dir)))))
      (finally (doseq [f (reverse (file-seq dir))] (io/delete-file f))))))

(deftest desktop-upgrades-a-stopped-profile-once
  (let [dir (.toFile (Files/createTempDirectory "desktop-history" (make-array java.nio.file.attribute.FileAttribute 0)))
        root (io/file dir "server") origin "http://127.0.0.1:3466"
        old (server/open! {:data-dir root :origin origin})
        {:keys [user_id runner_id]} (try (account/local-start! (:accounts old)) (finally ((:shutdown! old))))
        file (io/file root "server.sqlite") sql (legacy/open! (str file))
        catalogue (models/service (str (io/file root "models.sqlite")))
        provider (models/create-provider! catalogue user_id {:name "Test" :protocol :openai-chat-completions
                                                             :base-url "https://example.invalid/v1"} "test-key")
        marker (io/file root "datalevin-only.edn")]
    (try
      (legacy/create! sql "prior" {:user-id user_id :runner-id runner_id :config {:user-id user_id} :title "旧线程"})
      (doseq [event [{:kind :input/queued :messages [{:text "读文件"}] :accepted-input? true}
                     {:kind :turn/started :turn 0 :messages [{:text "读文件"}]}
                     {:kind :round/started :turn 0 :round 0}
                     {:kind :round/completed :turn 0 :round 0
                      :result {:text "检查中" :content [] :tool-calls [{:id "tool" :name "read" :arguments {}}]}}
                     {:kind :tool/completed :turn 0 :round 0 :id "tool" :output "旧文件内容"}
                     {:kind :loop/ended :status :stopped}]]
        (legacy/commit! sql "prior" event))
      (jdbc/execute! sql ["CREATE TABLE unmapped (value TEXT)"])
      (jdbc/execute! sql ["INSERT INTO unmapped VALUES ('must not lose')"])
      (is (thrown? Exception (desktop/prepare! root nil)))
      (is (not (.exists marker)))
      (jdbc/execute! sql ["DROP TABLE unmapped"])
      (let [before (Files/readAllBytes (.toPath file))
            store (desktop/prepare! root nil)]
        (dotimes [_ 2]
          (is (= store (desktop/prepare! root nil)))
          (let [host (server/open! (assoc store :store :datalevin :origin origin))]
            (try
              (is (= [user_id runner_id] ((juxt :user_id :runner_id) ((:local-start! host)))))
              (is (= "旧线程" (get-in (session/read-progress (:db host) "prior") [:summary :title])))
              (let [history (pr-str (legacy/load-session (:db host) "prior"))]
                (doseq [text ["读文件" "检查中" "旧文件内容"]] (is (str/includes? history text))))
              (is (= "test-key" (models/current-credential (:models host) user_id (:id provider))))
              (finally ((:shutdown! host))))))
        (is (java.util.Arrays/equals before (Files/readAllBytes (.toPath file))))
        (io/delete-file (io/file (:data-dir store) "VERSION"))
        (is (thrown? Exception (desktop/prepare! root nil)))
        (is (thrown? Exception (server/open! {:data-dir root :origin origin}))))
      (finally (doseq [f (reverse (file-seq dir))] (io/delete-file f))))))

(deftest released-store-reopens-without-the-original-program
  (let [dir (.toFile (Files/createTempDirectory "released-store" (make-array java.nio.file.attribute.FileAttribute 0)))
        root (io/file dir "server") origin "http://127.0.0.1:3466"
        work (doto (io/file dir "server.cutover") .mkdir)
        generation (random-uuid) record {:generation generation :program "retired-build"}
        config {:data-dir root :origin origin :store :datalevin
                :title-task-for (fn [_ _] (m/sp "Generated"))
                :model-options-for (fn [_ _] {:round-task (fn [_ _] (m/sp {:model "fixture" :text "answer"
                                                                           :stop-reason "Complete" :tool-calls []}))})}]
    (try
      (let [{:keys [conn shutdown!]} (candidate/open! {:target root})
            {:keys [user_id runner_id]} (try
                                         (let [identity (auth/local-start! conn origin 1)]
                                           (d/transact! conn [{:store/key :main :store/import-manifest {:binding record}}])
                                           identity)
                                         (finally (shutdown!)))]
        (spit (io/file root "datalevin-only.edn") (pr-str {:store :datalevin :generation generation}))
        (spit (io/file work "committed.edn") (pr-str record))
        (is (thrown? Exception (server/open! config)))
        (spit (io/file work "released.edn") (pr-str record))
        (is (thrown? Exception (server/open! (assoc config :generation (random-uuid)))))
        (is (thrown? Exception (server/open! (assoc config :update-probe? true))))
        (let [{:keys [accounts local-start! runners catalogue handler db shutdown! conn]} (server/open! config)
              _ (is (thrown? Exception (server/open! config)))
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
               (finally ((:shutdown! host))))))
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
