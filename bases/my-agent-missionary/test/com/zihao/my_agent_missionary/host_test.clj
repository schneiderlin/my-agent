(ns com.zihao.my-agent-missionary.host-test
  (:require [com.zihao.agent-account.service :as account]
            [clojure.data.json :as json]
            [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.string]
            [clojure.test :refer [deftest is testing]]
            [missionary.core :as m]
            [next.jdbc :as jdbc]
            [com.zihao.agent-graph.interface :as graph]
            [com.zihao.agent-learning.interface :as learning]
            [com.zihao.agent-memory.interface :as memory]
            [com.zihao.agent-runner-server.interface :as runner]
            [com.zihao.my-agent-missionary.dev :as dev]
            [com.zihao.my-agent-missionary.preferences :as preferences]
            [com.zihao.my-agent-missionary.server :as server]
            [com.zihao.my-agent-missionary.service-test :refer [await!]]
            [ring.util.codec :as codec]
            [ring.websocket :as ws]
            [ring.websocket.protocols :as wsp]
            [com.zihao.agent-session.interface :as session-store])
  (:import [java.nio.file Files]
           [java.nio.file.attribute FileAttribute]))

(deftest retired-host-credentials-drive-dev-auth
  (let [file (java.io.File/createTempFile "legacy-auth" ".json")]
    (try
      (spit file (json/write-str
                   {:github_client_id "github-client"
                    :github_client_secret "github-secret"
                    :magic_link {:from "My Agent <login@example.test>"
                                 :resend_api_key "resend-secret"}}))
      (with-redefs [dev/legacy-config-path #(.getPath file)]
        (let [config (dev/dev-config {:dev-mail-file "unused.log"})]
          (is (= {:client-id "github-client" :client-secret "github-secret"}
                 (:github config)))
          (is (= {:from "My Agent <login@example.test>" :api-key "resend-secret"}
                 (:mail config)))
          (is (nil? (:send! config))
              "real inherited mail credentials must not be replaced by the log-only sender")))
      (finally (io/delete-file file)))))

(deftest dev-mail-file-remains-the-no-credentials-fallback
  (with-redefs [dev/legacy-config-path (constantly nil)]
    (is (fn? (:send! (dev/dev-config {:dev-mail-file "dev-mail.log"}))))))

(deftest a-config-file-cannot-supply-the-agent-definition
  ;; The host owns its prompt and tool schemas in code. A config copied forward by
  ;; an upgrade keeps working, and its leftover definition has no effect at all.
  (let [file (java.io.File/createTempFile "host-config" ".edn")]
    (try
      (spit file (pr-str {:port 3466
                          :agent-definition {:id "stale" :prompt "old" :tools []}}))
      (is (= {:port 3466} (server/file-config (.getPath file))))
      (spit file (pr-str {:port 3466}))
      (is (= {:port 3466} (server/file-config (.getPath file))))
      (finally (io/delete-file file)))))

(defn- host-options
  "The default `server/open!` configuration. A test that needs another agent
   definition or its own model behaviour merges over this.

   Titles are injected at the account boundary (`:title-task-for`) because the
   product generates them with the account's MiniMax model, which no test
   account has. Hooks run on the calling thread so a committed event and the
   title it produces are one observation."
  [dir sent title-calls]
  (let [db (delay (session-store/open! (str (io/file dir "server.sqlite"))))]
    {:data-dir (str dir) :origin "https://agent.test"
     :agent-definition {:id "shared" :prompt "test" :tools []}
     :send! #(reset! sent %)
     :model-options-for
     (fn [_ _]
       {:round-task (fn [_ _] m/never)})
     :title-task-for
     (fn [user-id id]
       (m/sp
         (let [journal (:journal (session-store/load-session @db id))]
           (swap! title-calls conj [user-id id journal])
           (str "主题：" (:text (first journal))))))
     :hook-options {:execute! (fn [work] (work))
                    :schedule! (fn [_ _] nil)}}))

(defn with-host
  "Open one host, one admin and one magic-link user for the duration of `f`."
  ([f] (with-host {} f))
  ([overrides f]
   (let [dir (.toFile (Files/createTempDirectory "product-host" (make-array FileAttribute 0)))
         sent (atom nil)
         title-calls (atom [])
         host (server/open! (merge (host-options dir sent title-calls) overrides))
         accounts (:accounts host)
         admin (:user_id (account/bootstrap-admin! accounts "Admin"))
         uid (:user_id (account/create-user! accounts admin {:label "User"}))]
     (try
       (account/bind-identity! accounts admin uid "email" "user@example.test")
       (account/request-magic! accounts "user@example.test" "/")
       (let [token (:token (account/confirm-magic! accounts (last (clojure.string/split (:url @sent) #"="))))]
         (f {:host host :admin admin :uid uid :token token :dir dir :title-calls title-calls}))
       (finally ((:shutdown! host))
                (doseq [file (reverse (file-seq dir))] (io/delete-file file)))))))

(defn request! [host token method uri data]
  (let [done (promise)]
    ((:handler host)
     {:request-method method :uri uri
      :headers {"cookie" (str "server-session=" token) "origin" "https://agent.test"
                "content-type" "application/json"}
      :body (when data (json/write-str data))}
     #(deliver done %) #(deliver done %))
    (let [response (deref done 5000 ::timeout)]
      (when (= ::timeout response) (throw (ex-info "HTTP response timed out" {})))
      (update response :body #(if (string? %) (json/read-str % :key-fn keyword) %)))))

(deftest agent-directory-http-keeps-account-declarations-private
  (with-host
    (fn [{:keys [host token uid admin]}]
      (let [draft {:name "Triage" :prompt "Summarize the reported problem." :tool_ids ["list_threads"]}
            post! #(request! host token :post "/api/agents" %)
            catalog #(get-in (request! host token :get "/api/agents" nil) [:body :agents])
            {:keys [status body]} (post! draft)
            id (get-in body [:agent :id])
            path (str "/api/agents/" id)
            directory (:agent-directory host)]
        (is (= 401 (:status (request! host "bad" :get "/api/agents" nil))))
        (is (true? (get-in (request! host token :get "/api/runtime" nil) [:body :agent_directory])))
        (is (= 201 status))
        (is (= draft (select-keys (some #(when (= id (:id %)) %) (catalog)) (keys draft))))
        (is (= 422 (:status (post! (assoc draft :tool_ids [learning/question-tool])))))
        (is (= 422 (:status (post! (assoc draft :workflow_kind "learn-teach")))))
        (is (= 403 (:status (request! host token :put "/api/agents/learn-teach" draft))))
        (testing "Router is shared and read-only, but its declaration can seed an account copy"
          (let [{:keys [agents tools]} ((:list! directory) uid)
                router (some #(when (= "router" (:id %)) %) agents)
                selectable? (set (map :id tools))
                copy (update (select-keys router (keys draft)) :tool_ids #(filterv selectable? %))]
            (is (true? (:builtin router)))
            (is (some #{router} (:agents ((:list! directory) admin))))
            (is (= 403 (:status (request! host token :delete "/api/agents/router" nil))))
            (is (= 422 (:status (post! (assoc copy :tool_ids ["edit_memory"])))))
            (is (= 201 (:status (post! copy))))))
        (testing "a second account cannot read, select, or delete a private declaration"
          (is (not-any? #(= id (:id %)) (:agents ((:list! directory) admin))))
          (is (= :invalid_agent
                 (try ((:resolve! directory) admin id) (catch clojure.lang.ExceptionInfo e (:code (ex-data e))))))
          (is (= :agent_not_found
                 (try ((:delete! directory) admin id) (catch clojure.lang.ExceptionInfo e (:code (ex-data e)))))))
        (is (= "Updated" (get-in (request! host token :put path (assoc draft :name "Updated")) [:body :agent :name])))
        (is (= "Updated" (:name ((:resolve! directory) uid id))))
        (is (= {:deleted true} (:body (request! host token :delete path nil))))
        (is (not-any? #(= id (:id %)) (catalog)))))))

(deftest external-runtime-does-not-require-a-catalogue-model
  (with-host {:external-runtimes #{:dsh}
              :agent-definition {:id "normal" :prompt "test" :tools []}}
    (fn [{:keys [host token uid]}]
      (let [binding {:runner_id "r" :workdir "/work"}
            create! #(request! host token :post "/api/sessions" (merge binding %))
            runtime-body (:body (request! host token :get "/api/runtime" nil))
            agents (get-in (request! host token :get "/api/agents" nil) [:body :agents])]
        (runner/register! (:runners host) "r"
                          {:token (Object.)
                           :request-task
                           (fn [{:keys [op]}]
                             ;; Each answer is the shape its producer sends —
                             ;; `my-agent-runner.runtime/local-context` for a
                             ;; directory, `external-agent/presets!` for a Runner's
                             ;; preset list — because a fake that invents a shape
                             ;; hides the reply the Server will really read.
                             (m/sp (case op
                                     :agent-presets {:state :ok :presets [{:id "standard"}]}
                                     :context {:state :ok
                                               :agents_md {:path "/work/AGENTS.md"
                                                           :content "# Guidance"}
                                               :shell_instructions nil
                                               :skills [{:name "s" :description "A skill"
                                                         :path "/work/.agents/skills/s/SKILL.md"
                                                         :scope "repo"
                                                         :source "repo-agents-skills"}]}
                                     {:state :ok})))})
        ((:report! ((:for-user (:catalogue host)) uid)) "r"
         {:device-name "Runner" :directories ["/work"]})
        (is (= ["builtin" "dsh"] (:runtimes runtime-body)))
        (is (not-any? :runner_model agents))
        (testing "DSH presets endpoint accepts runtime instead of agent_id"
          (let [{:keys [status body]} (request! host token :post "/api/agent-presets"
                                                (assoc binding :runtime "dsh"))]
            (is (= 200 status))
            (is (= [{:id "standard"}] (:presets body))))
          (is (= 400 (:status (request! host token :post "/api/agent-presets"
                                        (assoc binding :runtime "builtin"))))))
        (let [{:keys [status body]} (create! {:runtime "dsh" :agent_id "normal"})]
          (is (= 201 status))
          (when-let [id (:session_id body)]
            (let [{:keys [summary metadata]} ((:metadata-for (:sessions host)) uid id)]
              (is (= "normal" (:agent-id summary)))
              (is (nil? (:model-id summary)))
              (is (= {:kind :dsh} (get-in metadata [:config :runtime]))))))
        (testing "a preset is one the Runner reports for this directory"
          (let [{:keys [status body]} (create! {:runtime "dsh" :agent_id "normal" :preset_id "unknown"})]
            (is (= 422 status))
            (is (= "invalid_agent_preset" (get-in body [:error :code]))))
          (let [{:keys [status body]} (create! {:runtime "dsh" :agent_id "normal" :preset_id "standard"})]
            (is (= 201 status))
            (when-let [id (:session_id body)]
              (is (= {:kind :dsh :preset-id "standard"}
                     (get-in ((:metadata-for (:sessions host)) uid id)
                             [:metadata :config :runtime]))))))
        (testing "DSH rejects non-Normal agents and non-Native environments"
          (doseq [payload [{:runtime "dsh" :agent_id "learn-teach"}
                           {:runtime "dsh" :agent_id "router"}
                           {:runtime "dsh" :agent_id "normal" :environment "server"}]]
            (let [{:keys [status body]} (request! host token :post "/api/sessions"
                                                  (if (:environment payload) payload (merge binding payload)))]
              (is (= 422 status))
              (is (= "unsupported_execution" (get-in body [:error :code]))))))
        (doseq [extra [{} {:preset_id "standard"}]]
          (testing (str "only a runtime that owns its model takes a preset " (pr-str extra))
            (let [{:keys [status body]} (create! (merge {:agent_id "router"} extra))]
              (is (= 400 status))
              (is (= "invalid_session" (get-in body [:error :code]))))))))))

(deftest authenticated-http-preferences-and-safe-rejections
  (with-host
    (fn [{:keys [host token uid]}]
      (is (= 401 (:status (request! host "bad" :get "/api/preferences" nil))))
      (is (= "classic" (get-in (request! host token :get "/api/preferences" nil)
                               [:body :design_system])))
      (is (= {:design_system "graphite"
              :enter_to_send true :auto_thread_title true}
             (:body (request! host token :patch "/api/preferences" {:design_system "graphite"}))))
      (testing "the send gesture is one boolean preference beside the others"
        (is (false? (get-in (request! host token :patch "/api/preferences"
                                      {:enter_to_send false})
                            [:body :enter_to_send])))
        (is (false? (get-in (request! host token :get "/api/preferences" nil)
                            [:body :enter_to_send])))
        (is (= 422 (:status (request! host token :patch "/api/preferences"
                                     {:enter_to_send "false"}))))
        (is (true? (get-in (request! host token :patch "/api/preferences"
                                     {:enter_to_send true})
                           [:body :enter_to_send]))))
      (testing "automatic Thread naming is one boolean preference beside the others"
        (is (true? (get-in (request! host token :get "/api/preferences" nil)
                           [:body :auto_thread_title]))
            "a fresh account lets the Server name its Threads")
        (is (false? (get-in (request! host token :patch "/api/preferences"
                                      {:auto_thread_title false})
                            [:body :auto_thread_title])))
        (is (= 422 (:status (request! host token :patch "/api/preferences"
                                      {:auto_thread_title "false"})))))
      (testing "unsupported systems and retired appearance fields cannot change preferences"
        (doseq [patch [{:design_system "custom"} {:design_system nil} {:design_system true}
                       {:theme_id "classic"} {:appearance_mode "dark"}
                       {:theme_document {}} {:theme_revision 1}]]
          (let [result (request! host token :patch "/api/preferences" patch)]
            (is (= 422 (:status result)) (pr-str patch))
            (is (= "invalid_preferences" (get-in result [:body :error :code])))))
        (is (= 404 (:status (request! host token :put "/api/preferences/theme" {}))))
        (is (= "graphite" (get-in (request! host token :get "/api/preferences" nil)
                                  [:body :design_system]))))
      (is (= 404 (:status (request! host token :post "/api/sessions/foreign/messages" {:text "hi"}))))
      ((:report! ((:for-user (:catalogue host)) uid)) "offline" {:device-name "Offline" :directories ["/work"]})
      (let [result (request! host token :post "/api/sessions"
                            {:model_id "m" :runner_id "offline" :workdir "/work"})]
        (is (= 409 (:status result)))
        (is (= "runner_offline" (get-in result [:body :error :code]))))
      (is (= 400 (:status (request! host token :post "/api/sessions/x/cancel" {:turn_id -1})))))))

(deftest legacy-design-system-fallback-survives-preference-updates
  (with-open [db (jdbc/get-connection {:dbtype "sqlite" :dbname ":memory:"})]
    (jdbc/execute! db ["CREATE TABLE product_preferences (
                         user_id TEXT PRIMARY KEY, theme_id TEXT NOT NULL DEFAULT 'classic',
                         appearance_mode TEXT NOT NULL DEFAULT 'light', theme_document TEXT,
                         theme_revision INTEGER NOT NULL DEFAULT 0)"])
    (jdbc/execute! db ["INSERT INTO product_preferences VALUES
                         ('a','graphite','dark','not JSON',7), ('b','custom','system',NULL,0)"])
    (let [legacy-data #(jdbc/execute! db ["SELECT theme_id, appearance_mode, theme_document,
                                                 theme_revision FROM product_preferences ORDER BY user_id"])
          before (legacy-data)
          {:keys [read! update!]} (preferences/service db)]
      (is (= "classic" (:design_system (read! "b"))))
      (is (= "graphite" (:design_system (read! "a"))))
      (is (= "graphite" (:design_system (update! "a" {:enter_to_send false}))))
      (is (= "classic" (:design_system (update! "a" {:design_system "classic"}))))
      (is (= {:design_system "classic" :auto_thread_title true :enter_to_send false}
             ((:read! (preferences/service db)) "a")))
      (update! "a" {:design_system "minimal"})
      (is (= "minimal" (:design_system ((:read! (preferences/service db)) "a"))))
      (is (= before (legacy-data))))))

(deftest archive-tree-is-account-scoped-and-atomic
  (with-host
    (fn [{:keys [host token uid]}]
      (let [sessions (:sessions host)
            create! (fn [id parent] ((:create! sessions) id {:user-id uid :parent-session-id parent}))
            archived? #(get-in ((:metadata-for sessions) uid %) [:summary :archived?])
            archive #(-> (request! host token :post (str "/api/sessions/" %1 "/archive-tree") {:total %2}) :status)]
        (create! "root" nil)
        (create! "child" "root")
        (create! "leaf" "child")
        (create! "sibling" "root")
        (create! "other" nil)
        ((:create! sessions) "foreign" {:user-id "another-user"})
        (is (= 404 (archive "foreign" 2)))
        (is (= 200 (:status (request! host token :post "/api/sessions/child/archive" {:archived true}))))
        (is (not (archived? "leaf")))
        (is (= 409 (archive "root" 4)))
        (is (not-any? archived? ["root" "leaf" "sibling"]))
        (is (= 200 (archive "root" 3)))
        (is (every? archived? ["root" "child" "leaf" "sibling"]))
        (is (not (archived? "other")))
        (create! "new-child" "other")
        ((:create! sessions) "locked" {:user-id uid :parent-session-id "other" :config {:read-only? true}})
        (is (= 409 (archive "other" 3)))
        (is (not-any? archived? ["other" "new-child" "locked"]))))))

(deftest title-generation-is-owned-and-only-updates-the-session-summary
  (with-host
    (fn [{:keys [host token uid dir title-calls]}]
      (let [sessions (:sessions host)
            db (session-store/open! (str (io/file dir "server.sqlite")))
            config {:user-id uid :model-id "frozen-model"}]
        ((:create! sessions) "own" {:user-id uid :title "old" :config config})
        ((:create! sessions) "foreign" {:user-id "another-user" :title "private"})
        (session-store/commit! db "own" {:kind :input/queued :messages [{:text "本地模型"}]})
        (session-store/commit! db "own" {:kind :turn/started :turn 0 :messages [{:text "本地模型"}]})
        (let [before (session-store/load-session db "own")]
          (is (= 404 (:status (request! host token :post "/api/sessions/foreign/generate-title" {}))))
          (is (empty? @title-calls))
          (is (= {:title "主题：本地模型"}
                 (:body (request! host token :post "/api/sessions/own/generate-title" {}))))
          (is (= "主题：本地模型" (get-in ((:metadata-for sessions) uid "own") [:summary :title])))
          (is (= [uid "own"] (take 2 (first @title-calls)))
              "the title is generated for the account and Thread, not from the Thread's model")
          (is (= (:journal before) (nth (first @title-calls) 2))
              "it summarizes the durable journal")
          (is (= before (session-store/load-session db "own"))
              "generating a title never touches execution state")
          (is (= 200 (:status (request! host token :post "/api/sessions/own/archive" {:archived true}))))
          (is (true? (get-in ((:metadata-for sessions) uid "own") [:summary :archived?]))))))))

(deftest an-account-without-a-title-model-cannot-generate-one
  (with-host
    {:title-task-for (fn [_ _] nil)}
    (fn [{:keys [host token uid]}]
      ((:create! (:sessions host)) "s" {:user-id uid})
      (is (= 422 (:status (request! host token :post "/api/sessions/s/generate-title" {}))))
      (is (nil? (get-in ((:metadata-for (:sessions host)) uid "s") [:summary :title]))))))

(defn- await-value!
  "Polls `f` until it returns a non-nil value. The Turn itself is asynchronous, so
   a title written by a post-commit hook has to be waited for, not assumed."
  [f]
  (loop [attempt 0]
    (let [value (f)]
      (cond
        (some? value) value
        (< attempt 200) (do (Thread/sleep 10) (recur (inc attempt)))
        :else ::timeout))))

(def ^:private completed-round-model
  "A model options callback whose Round answers immediately, so a Turn completes
   the way it would against a provider."
  (fn [_ _]
    {:round-task (fn [_ _]
                   (m/sp {:model "test" :content [] :text "回答" :tool-calls []
                                :stop-reason "Complete"}))}))

(deftest a-finished-first-turn-names-the-thread-without-any-command
  (with-host
    {:model-options-for completed-round-model}
    (fn [{:keys [host uid title-calls]}]
      (let [sessions (:sessions host)
            config {:user-id uid :model-id "m" :context-window 100000
                    :max-output-tokens 10000}
            title #(get-in ((:metadata-for sessions) uid "auto") [:summary :title])
            send! #(await! ((:submit-message! ((:session-for! sessions) "auto")) {:text %}))]
        ((:create! sessions) "auto" {:user-id uid :config config})
        (send! "自动标题")
        (is (= "主题：自动标题" (await-value! title))
            "the first completed Turn names the Thread, with no rename command")
        (is (= [[uid "auto"]] (mapv #(subvec % 0 2) @title-calls)))
        (testing "a Thread is named once, however many Turns follow"
          (send! "第二轮")
          (Thread/sleep 100)
          (is (= [[uid "auto"]] (mapv #(subvec % 0 2) @title-calls))))
        (testing "a user rename survives, and stops further automatic naming"
          ((:rename! sessions) uid "auto" "手动")
          (send! "第三轮")
          (Thread/sleep 100)
          (is (= "手动" (title)))
          (is (= 1 (count @title-calls))))))))

(deftest an-account-can-turn-automatic-naming-off
  (with-host
    {:model-options-for completed-round-model}
    (fn [{:keys [host uid title-calls]}]
      (let [sessions (:sessions host)
            config {:user-id uid :model-id "m" :context-window 100000
                    :max-output-tokens 10000}]
        ((:update! (:preferences host)) uid {:auto_thread_title false})
        ((:create! sessions) "auto" {:user-id uid :config config})
        (await! ((:submit-message! ((:session-for! sessions) "auto")) {:text "不要自动命名"}))
        (Thread/sleep 200)
        (is (nil? (get-in ((:metadata-for sessions) uid "auto") [:summary :title])))
        (is (empty? @title-calls))))))

(deftest disable-holds-running-session-until-explicit-resume
  (with-host
    (fn [{:keys [host admin uid dir]}]
      (let [sessions (:sessions host)
            db (session-store/open! (str (io/file dir "server.sqlite")))]
        ((:create! sessions) "s" {:user-id uid :runner-id "r" :workdir "/work" :config {:user-id uid}})
        (await! ((:submit-message! ((:session-for! sessions) "s")) {:text "hello"}))
        (account/set-active! (:accounts host) admin uid false)
        (is (true? (get-in (session-store/load-session db "s") [:state :execution-held?])))
        (account/set-active! (:accounts host) admin uid true)
        (is (true? (get-in (session-store/load-session db "s") [:state :execution-held?])))
        (await! ((:resume-execution! sessions) "s"))
        (is (false? (get-in (session-store/load-session db "s") [:state :execution-held?])))
        (is (nil? @(:failures host)))))))

(deftest socket-subscription-is-user-bound-and-revocation-closes-it
  (with-host
    (fn [{:keys [host token uid]}]
      (let [request {:headers {"cookie" (str "server-session=" token)
                               "origin" "https://agent.test" "connection" "Upgrade" "upgrade" "websocket"}}
            packets (promise) closed (promise)
            s (reify
                wsp/Socket
                (-open? [_] (not (realized? closed)))
                (-send [_ _]) (-ping [_ _]) (-pong [_ _])
                (-close [_ _ _] (deliver closed true))
                wsp/AsyncSocket
                (-send-async [_ message success _]
                  (let [packet (edn/read-string message)]
                    (when (seq (:values packet)) (deliver packets packet)))
                  (success)))
            listener (::ws/listener ((:browser-socket-response host) request))]
        (try
          ((:on-open listener) s)
          ((:on-message listener) s (pr-str {:ops [{:op :subscribe :slot 1 :key [:client :session/index {}]}]}))
          (is (= {:kind :snapshot :sessions {}} (get-in (deref packets 5000 {}) [:values 1])))
          (is (= uid (:user_id (account/browser-identity (:accounts host) token))))
          (account/logout! (:accounts host) token)
          (is (true? (deref closed 5000 false)))
          (is (empty? @(:connections (:accounts host))))
          (finally ((:on-close listener) s 1000 "test complete")))))))

(deftest host-runner-socket-accepts-issued-credentials-and-rejects-invalid-ones
  (with-host
    (fn [{:keys [host uid]}]
      (let [accounts (:accounts host)
            grant (account/device-start! accounts "runner-one")
            _ (account/device-approve! accounts uid (:user_code grant))
            token (:token (account/device-poll! accounts (:device_code grant)))
            request {:headers {"authorization" (str "Bearer " token)
                               "connection" "Upgrade" "upgrade" "websocket"}}
            listener (::ws/listener ((:runner-socket-response host) request))]
        (try
          (is (fn? (:on-open listener)))
          (is (= 401 (try
                       ((:runner-socket-response host)
                        (assoc-in request [:headers "authorization"] "Bearer invalid"))
                       nil
                       (catch clojure.lang.ExceptionInfo e (:status (ex-data e))))))
          (finally ((:on-close listener) nil 1000 "test complete")))))))

(defn until
  "Poll `pred` until it holds or `deadline-ms` elapses."
  ([deadline-ms pred] (until deadline-ms 20 pred))
  ([deadline-ms interval pred]
   (let [deadline (+ (System/currentTimeMillis) (long deadline-ms))]
     (loop []
       (cond
         (pred) true
         (< deadline (System/currentTimeMillis)) false
         :else (do (Thread/sleep (long interval)) (recur)))))))

(deftest existing-thread-resolves-current-agent-for-model-and-dispatch
  (let [remaining (atom true)
        seen (atom [])
        round {:model "fixture" :text "" :content []
               :stop-reason "ToolUse"
               :tool-calls [{:id "selected" :name "list_threads" :args {}}
                            {:id "server" :name "send_message" :args {}}
                            {:id "runner" :name "bash" :args {"command" "pwd"}}]}]
    (with-host
      {:model-options-for (fn [_ {:keys [config]}]
                            {:round-task (fn [_ _]
                                           (m/sp (swap! seen conj config)
                                                 (if (compare-and-set! remaining true false)
                                                   round
                                                   (assoc round :stop-reason "Complete" :tool-calls []))))})}
      (fn [{:keys [host uid dir token]}]
        (let [directory (:agent-directory host)
              sessions (:sessions host)
              model (first (get-in (request! host token :post "/api/providers" {:preset_id "minimax" :api_key "fixture"})
                                   [:body :models]))
              {:keys [id]} ((:create! directory) uid {:name "Index" :prompt "Old prompt." :tool_ids ["bash"]})
              definition ((:resolve! directory) uid id)
              db (session-store/open! (str (io/file dir "server.sqlite")))
              output (fn [call-id]
                       (get-in (session-store/load-session db "restricted")
                               [:state :turns 0 :rounds 0 :tools call-id :output]))]
          ((:create! sessions) "restricted" {:user-id uid :agent-id id
                                             :config {:user-id uid :agent-definition definition :model-id (:id model)
                                                      :context-window 100000 :max-output-tokens 10000}})
          (is (= :agent_in_use (try ((:delete! directory) uid id)
                                    (catch clojure.lang.ExceptionInfo e (:code (ex-data e))))))
          ((:update! directory) uid id {:name "Updated" :prompt "New tools." :tool_ids ["list_threads"]})
          (await! ((:submit-message! ((:session-for! sessions) "restricted")) {:text "List threads"}))
          (is (until 3000 #(some? (output "runner"))))
          (is (= (:max-output-tokens model) (:max-output-tokens (first @seen))))
          (is (= "New tools." (get-in (first @seen) [:agent-definition :prompt])))
          (is (contains? (:value (output "selected")) :rows))
          (is (= "tool_not_allowed" (:code (output "server"))))
          (is (= "tool_not_allowed" (:code (output "runner")))))))))

(deftest asset-inspection-reaches-the-next-round-without-a-runner
  (let [path (atom nil) inspected (promise)
        round {:model "fixture" :content [] :text "" :stop-reason "Complete" :tool-calls []}]
    (with-host
      {:model-options-for
       (fn [_ _]
         {:round-task (fn [journal _]
                        (m/sp
                          (if (= :tool (:role (last journal)))
                            (do (deliver inspected (last journal)) round)
                            (assoc round :stop-reason "ToolUse" :tool-calls
                                   [{:id "inspect" :name "view_media" :args {"path" @path}}]))))})}
      (fn [{:keys [host uid]}]
        (let [sessions (:sessions host)
              asset ((:upload! (:media host)) uid {:name "shot.png" :media_type "image/png" :data_base64 "AQID"})]
          (reset! path (str "asset:" (:id asset)))
          ((:create! sessions) "inspect" {:user-id uid :config {:user-id uid
                                                                :agent-definition {:id "normal" :tools [{:name "view_media"}]}
                                                                :context-window 100000 :max-output-tokens 10000}})
          (await! ((:submit-message! ((:session-for! sessions) "inspect")) {:text "Inspect"}))
          (is (= [{:id (:id asset)}] (:images (deref inspected 3000 nil))))
          ;; The first-turn title hook still writes to the fixture database after the round.
          (await-value! #(get-in ((:metadata-for sessions) uid "inspect") [:summary :title])))))))

(deftest memory-assertion-reaches-the-next-model-round
  (let [next-round (atom nil)
        call {:id "recall" :name "memory" :args {"code" "(mem/schema)"}}
        round {:model "fixture" :text "" :content [] :stop-reason "Complete" :tool-calls []}]
    (with-redefs [memory/service (fn [_] {:evaluate (fn [_ _ _] (throw (AssertionError.)))
                                          :snapshot (fn [_ agent] agent) :shutdown! (fn [])})]
      (with-host
        {:model-options-for
         (fn [_ _]
           {:round-task (fn [journal _]
                          (m/sp
                            (if (= :tool (:role (last journal)))
                              (do (reset! next-round (last journal)) round)
                              (assoc round :stop-reason "ToolUse" :tool-calls [call]))))})}
        (fn [{:keys [host uid]}]
          (let [sessions (:sessions host)]
            ((:create! sessions) "assertion" {:user-id uid :config {:user-id uid
                                                                     :agent-definition {:id "normal" :tools [memory/tool-definition]}
                                                                     :context-window 100000 :max-output-tokens 10000}})
            (let [runtime ((:session-for! sessions) "assertion")]
              (await! ((:submit-message! runtime) {:text "Recall"}))
              (await! ((:stop! runtime)))
              (await! (:result runtime))
              (is (= "recall" (:id @next-round)))
              (is (clojure.string/starts-with? (str (:text @next-round)) "Tool failed:")))))))))

(deftest memory-reads-owned-history-without-a-runner
  (let [first? (atom true)
        round {:model "fixture" :text "" :content [] :stop-reason "Complete" :tool-calls []}]
    (with-host
      {:agent-definition {:id "normal" :prompt "test" :tools []}
       :model-options-for
       (fn [_ _]
         {:round-task (fn [_ _]
                        (m/sp (if (compare-and-set! first? true false)
                                (assoc round :stop-reason "ToolUse" :tool-calls
                                       [{:id "recall" :name "memory"
                                         :args {"code" "(count (:rows (mem/threads {})))"}}])
                                round)))})}
      (fn [{:keys [host uid dir]}]
        (let [sessions (:sessions host)
              agent ((:resolve! (:agent-directory host)) uid "normal")
              db (session-store/open! (str (io/file dir "server.sqlite")))
              output #(get-in (session-store/load-session db "recaller")
                              [:state :turns 0 :rounds 0 :tools "recall" :output])]
          ((:create! sessions) "recaller" {:user-id uid :config {:user-id uid :agent-definition agent
                                                                  :context-window 100000 :max-output-tokens 10000}})
          (await! ((:submit-message! ((:session-for! sessions) "recaller")) {:text "Count threads"}))
          (is (until 8000 #(some? (output))))
          (is (= "1" (:output (output))) (pr-str (output))))))))

(deftest answers-route-wakes-one-parked-question
  (let [asked (atom 0)
        model-journals (atom [])
        question {"kind" "single-choice"
                  "prompt" "What does a closure capture?"
                  "options" [{"id" "environment" "label" "Its lexical environment"}
                             {"id" "stack" "label" "The stack pointer"}]
                  "answer_fields" {"confidence" true}}
        round {:text "Let us check what you already know."
               :content []
               :stop-reason "ToolUse"
               :tool-calls [{:id "call-1" :name learning/question-tool :args question}]}
        round-task (fn [journal _]
                     (swap! model-journals conj journal)
                     (if (= 1 (swap! asked inc))
                       (m/sp round)
                       ;; The answered turn continues into a round that never
                       ;; finishes, so it stays open for the rest of the test.
                       m/never))
        definition {:id "tutor" :prompt "Teach by asking."
                    :workflow-kind learning/workflow-kind
                    ;; A frozen declaration must not re-enable the retired round wrapper.
                    :tools [learning/question-tool-definition
                            {:name "plan_init" :input-schema {}}]}
        answer-body (fn [option-id]
                      {:turn_id 0 :round_id 0 :tool_id "call-1"
                       :answer {:selected_option_ids [option-id] :confidence 90}})]
    (with-host
      {:agent-definition definition
       :model-options-for (fn [_ _] {:round-task round-task})}
      (fn [{:keys [host token uid dir]}]
        (let [sessions (:sessions host)
              db (session-store/open! (str (io/file dir "server.sqlite")))
              state #(session-store/load-session db "live")
              ;; A tool node only exists once its output is durable, so while the
              ;; question is still unanswered it is visible through the round's
              ;; tool call, which is exactly what the answer path reads.
              asked? #(some? (get-in (state) [:state :turns 0 :rounds 0
                                             :tool-calls "call-1" :args]))
              tool #(get-in (state) [:state :turns 0 :rounds 0 :tools "call-1"])
              next-round #(get-in (state) [:state :turns 0 :rounds 1])
              answer! (fn [body] (request! host token :post "/api/sessions/live/answers" body))]
          ;; The loop's compaction budget comes from the frozen session config
          ;; (`loop/start!` prefers it over the model options), exactly as
          ;; production freezes it through the model catalogue.
          ((:create! sessions) "live" {:user-id uid
                                       :config {:user-id uid
                                                :agent-definition definition
                                                :context-window 100000
                                                :max-output-tokens 10000}})
          ((:create! sessions) "private" {:user-id "another-user"})
          (await! ((:submit-message! ((:session-for! sessions) "live")) {:text "teach me closures"}))
          (is (true? (until 5000 asked?)) "the committed round names the question")
          (testing "only the owner of the session can answer"
            (is (= 404 (:status (request! host token :post "/api/sessions/private/answers"
                                          (answer-body "environment"))))))
          (testing "a malformed identity is rejected before the session is read"
            (is (= 400 (:status (answer! (assoc (answer-body "environment") :turn_id -1)))))
            (is (= 400 (:status (answer! (dissoc (answer-body "environment") :tool_id))))))
          (testing "a rejected answer records nothing"
            (let [rejected (answer! (assoc-in (answer-body "environment")
                                              [:answer :selected_option_ids] []))]
              (is (= 422 (:status rejected)))
              (is (not (clojure.string/blank? (get-in rejected [:body :error :message]))))
              (is (nil? (tool)))))
          (testing "an accepted answer wakes the parked tool"
            (is (= 200 (:status (answer! (answer-body "environment")))))
            (when-not (until 1000 next-round)
              ;; The cell is registered immediately before the tool waits, so an
              ;; answer can land on the durable row while the runtime is not
              ;; parked yet. Repeating the identical answer is a durable no-op
              ;; that also resolves a late cell, which is cheaper than racing it.
              (is (= 200 (:status (answer! (answer-body "environment"))))))
            (is (true? (until 5000 next-round))
                "the answered turn continues into the next round")
            (is (= {:selected-option-ids ["environment"] :confidence 90}
                   (get-in (tool) [:output :value]))))
          (testing "the next model request gets the ordinary journal, including the answer"
            (is (true? (until 5000 #(= 2 (count @model-journals)))))
            (let [journal (peek @model-journals)]
              (is (= [:user :assistant :tool] (mapv :role journal)))
              (is (= (:journal (state)) journal))))
          (testing "the same answer twice is a durable no-op"
            (let [before (state)]
              (is (= 200 (:status (answer! (answer-body "environment")))))
              (is (= before (state)))))
          (testing "a different outcome for the same question conflicts"
            (let [conflict (answer! (answer-body "stack"))]
              (is (= 409 (:status conflict)))
              (is (= "tool_result_conflict" (get-in conflict [:body :error :code])))
              (is (= ["environment"] (get-in (tool) [:output :value :selected-option-ids])))))
          (testing "a cancelled turn has no question left to answer"
            (is (= {:turn-id 0 :status :cancelled}
                   (await! ((:cancel-turn! sessions) "live" 0))))
            (let [stale (answer! (answer-body "stack"))]
              (is (= 409 (:status stale)))
              (is (= "answer_stale" (get-in stale [:body :error :code])))
              (is (= ["environment"] (get-in (tool) [:output :value :selected-option-ids]))
                  "a stale answer is rejected before it can rewrite the row")))
          (is (nil? @(:failures host))))))))

(deftest roadmap-and-answer-share-the-ordinary-session-flow
  (let [journals (atom [])
        ref {:turn-id 0 :round-id 0 :tool-id "q"}
        edit {:id "add" :name "edit_learning_roadmap"
              :args {:operations [{:op "add_node" :node-id "A" :title "Scope" :status "mastered"}
                                  {:op "add_node" :node-id "B" :title "Closure"}
                                  {:op "add_edge" :from-node-id "A" :to-node-id "B"}
                                  {:op "set_focus" :node-id "A"}]}}
        question {:id "q" :name "ask_user_question"
                  :args {"kind" "multiple-choice" "prompt" "Which bindings are lexical?"
                         "node_ids" ["A" "B" "missing"]
                         "options" [{"id" "a" "label" "First"} {"id" "b" "label" "Second"} {"id" "c" "label" "Third"}]
                         "answer_fields" {"confidence" true}
                         "correct_answer_ids" ["c" "a"] "explanation" "First and third."}}
        expected {:nodes [{:id "A" :title "Scope" :status "mastered" :question-refs [ref]}
                          {:id "B" :title "Closure" :status "not_started" :question-refs [ref]}]
                  :edges [{:from "A" :to "B"}] :focus-node-id "A"}]
    (with-host
      {:model-options-for (fn [_ _]
                            {:round-task (fn [journal _]
                                           (swap! journals conj journal)
                                           (if (= 1 (count @journals))
                                             (m/sp {:stop-reason "ToolUse" :text "" :content []
                                                    :tool-calls [edit question]})
                                             m/never))})}
      (fn [{:keys [host uid token dir]}]
        (let [sessions (:sessions host)
              definition ((:resolve! (:agent-directory host)) uid "learn-teach")
              db (session-store/open! (str (io/file dir "server.sqlite")))
              tool-path [:turns 0 :rounds 0 :tools "q"]]
          ((:create! sessions) "roadmap" {:user-id uid :config {:user-id uid :agent-definition definition
                                                               :context-window 100000 :max-output-tokens 10000}})
          (let [runtime ((:session-for! sessions) "roadmap")
                pending (promise)
                answered (promise)
                cancel ((m/reduce (fn [_ value]
                                    (case (get-in value (conj tool-path :status))
                                      :running (deliver pending value)
                                      :completed (deliver answered value)
                                      nil)
                                    nil) nil (:signal runtime)) identity identity)]
            (try
              (await! ((:submit-message! runtime) {:text "Teach closures"}))
              (is (some? (deref pending 5000 nil)))
              (let [late ((:signal runtime) (fn []) (fn []))]
                (try
                  (let [snapshot @late]
                    (is (= :snapshot (:kind snapshot)))
                    (is (= "A" (get-in snapshot [:learning-roadmap :focus-node-id])))
                    (is (empty? (get-in snapshot [:learning-roadmap :nodes 0 :question-refs])))
                    (is (= :running (get-in snapshot (conj tool-path :status))))
                    (is (= [edit question] (get-in snapshot [:turns 0 :rounds 0 :result :tool-calls]))))
                  (finally (late))))
              (is (= 200 (:status (request! host token :post "/api/sessions/roadmap/answers"
                                           {:turn_id 0 :round_id 0 :tool_id "q"
                                            :answer {:selected_option_ids ["a" "c"] :confidence 60}}))))
              (let [delta (deref answered 5000 nil)]
                (is (= :delta (:kind delta)))
                (is (= expected (:learning-roadmap delta)))
                (is (= {:selected-option-ids ["a" "c"] :confidence 60 :correct true
                        :correct-answer-ids ["c" "a"] :explanation "First and third."}
                       (get-in delta (into tool-path [:output :value])))))
              (is (= expected (get-in (session-store/load-session db "roadmap") [:state :learning-roadmap])))
              (is (= [:user] (mapv :role (first @journals))))
              (is (until 5000 #(= [:user :assistant :tool :tool] (mapv :role (second @journals)))))
              (finally (cancel)))))))))

(deftest an-account-graph-is-served-from-its-own-folder
  (with-host
    (fn [{:keys [host token uid]}]
      (testing "a fresh account serves an empty, well-shaped graph"
        (let [{:keys [status body]} (request! host token :get "/api/graph" nil)]
          (is (= 200 status))
          (is (= [] (:nodes body)))
          (is (= [] (:propositions body)))
          (is (= [] (:imp_links body)))
          (is (= {} (:sessions body)))
          (is (= {} (:file_sources body)))
          (is (= {} (:node_sessions body)))
          (is (not (contains? body :positions)))
          (is (not (contains? body :file-sources))
              "the browser decoder only preserves keys it knows, so the body is snake_case")))
      (testing "the account's own assertions are served through the same path"
        (doseq [id ["n_power" "n_closed" "n_light"]]
          (graph/append-node! (:graph host) uid
                              {:id id :name id :statement id :provenance [{:chat-id "src_circuit"}]}))
        (graph/append-chain! (:graph host) uid {:id "arg_lamp" :premises ["n_power" "n_closed"]
                                                :conclusion "n_light" :provenance [{:chat-id "src_check"}]})
        (doseq [[id path] [["src_circuit" "circuit.md"] ["src_check" "check.md"]]]
          (graph/upsert-source! (:graph host) uid {:id id :file-path path}))
        (let [{:keys [status body]} (request! host token :get "/api/graph" nil)]
          (is (= 200 status))
          (is (= ["n_power" "n_closed" "n_light"] (mapv :id (:propositions body))))
          (is (= ["arg_lamp"] (mapv :id (:imp_links body))))
          ;; This test's parser keywordizes every key; the browser's does not, and
          ;; the wire layer test proves the id survives as data. Seeing the id
          ;; here means the Server did not re-spell it.
          (is (= {:src_circuit "circuit.md" :src_check "check.md"} (:file_sources body)))
          (is (= {} (:sessions body)) "this family has no chat sources")
          (is (not (contains? body :positions))))))))
(deftest extraction-settings-are-required-and-real-in-the-composed-host
  (with-host
    (fn [{:keys [host token]}]
      (testing "a fresh account has no slots and no finished runs"
        (is (= 200 (:status (request! host token :get "/api/graph/models" nil))))
        (is (= {:extractor nil :auditor nil}
               (:body (request! host token :get "/api/graph/models" nil))))
        (let [activity (:body (request! host token :get "/api/graph/status" nil))]
          (is (= [] (:extractions activity)))
          (is (string? (:graph_revision activity)))
          (is (= (:graph_revision activity)
                 (get-in (request! host token :get "/api/graph" nil) [:body :graph_revision])))))
      (testing "a slot naming no model in this account's catalogue is rejected"
        (let [{:keys [status body]} (request! host token :put "/api/graph/models"
                                             {:extractor_model_id "not-a-model"
                                              :auditor_model_id "also-not-a-model"})]
          (is (= 422 status))
          (is (= "model_not_found" (get-in body [:error :code])))
          (is (= {:extractor nil :auditor nil}
                 (:body (request! host token :get "/api/graph/models" nil)))
              "nothing was stored")))
      (testing "clearing both slots is accepted"
        (is (= {:extractor nil :auditor nil}
               (:body (request! host token :put "/api/graph/models"
                                {:extractor_model_id nil :auditor_model_id nil}))))))))

(deftest lite-follows-and-submits-to-the-owned-thread
  (let [started (promise) finish (m/dfv)]
    (with-host
      {:model-options-for (fn [_ _]
                            {:round-task (fn [_ emit!]
                                           (m/sp (deliver started emit!) (m/? finish)))})}
      (fn [{:keys [host token uid]}]
        (let [sessions (:sessions host)
              id "repair + 中文"
              query "thread=repair+%2B+%E4%B8%AD%E6%96%87"
              request (fn [method uri overrides]
                        (let [result (promise)]
                          ((:handler host)
                           (-> {:request-method method :uri uri :query-string query
                                :headers {"cookie" (str "server-session=" token)
                                          "origin" "https://agent.test"
                                          "content-type" "application/x-www-form-urlencoded"}}
                               (merge (dissoc overrides :headers))
                               (update :headers merge (:headers overrides)))
                           #(deliver result %) #(deliver result %))
                          result))
              await #(deref % 5000 {:status :timeout})
              body (codec/form-encode {"text" "看看 <main> + &"})]
          ((:create! sessions) id {:user-id uid :title "Repair · Lite"
                                  :config {:user-id uid :context-window 100000 :max-output-tokens 10000}})
          ((:create! sessions) "private" {:user-id "different-user" :title "Other user's thread"})
          (testing "the static UI is not needed, and ownership still gates both reads and writes"
            (let [index (await (request :get "/lite" {:query-string nil}))]
              (is (= 200 (:status index)))
              (is (clojure.string/includes? (:body index) "Repair · Lite"))
              (is (not (clojure.string/includes? (:body index) "Other user's thread"))))
            (is (= 401 (:status (await (request :get "/lite" {:headers {"cookie" ""}})))))
            (doseq [[method uri] [[:get "/lite"] [:get "/lite/updates"] [:post "/lite"]]]
              (is (= 404 (:status (await (request method uri {:query-string "thread=private" :body body}))))))
            (is (= 403 (:status (await (request :post "/lite" {:body body :headers {"origin" "https://elsewhere.test"}}))))))
          (testing "submitting once and following the redirect leaves one message in the same thread"
            (let [accepted (await (request :post "/lite" {:body body}))
                  emit! (deref started 5000 nil)]
              (is (= [303 (str "/lite?" query)] [(:status accepted) (get-in accepted [:headers "location"])]))
              (is (some? emit!))
              (when emit!
                (emit! {:kind :text-delta :text "从旧会话"})
                (let [initial (await (request :get "/lite" {}))
                      tag (second (re-find #"data-version='([^']+)'" (:body initial)))
                      follow (request :get "/lite/updates" {:headers {"x-lite-version" tag}})]
                  (is (clojure.string/includes? (:body initial) "看看 &lt;main&gt; + &amp;"))
                  (is (not (realized? follow)) "identical snapshots do not complete the pending read")
                  (emit! {:kind :text-delta :text "继续修。"})
                  (let [updated (await follow)]
                    (is (= 200 (:status updated)))
                    (is (clojure.string/includes? (:body updated) "从旧会话继续修。")))
                  (finish {:model "fixture" :stop-reason "Complete" :tool-calls []
                           :text "从旧会话继续修。" :content [{"text" "从旧会话继续修。"}]})
                  (let [reloaded (await (request :get "/lite" {}))]
                    (is (= 1 (count (re-seq #"看看 &lt;main&gt; \+ &amp;" (:body reloaded)))))))))))))))
