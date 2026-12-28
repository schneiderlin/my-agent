(ns com.zihao.my-agent-missionary.spaces-test
  (:require [clojure.test :refer [deftest is]]
            [com.zihao.agent-memory.interface :as memory]
            [com.zihao.agent-runner-server.interface :as runner]
            [com.zihao.agent-session.interface :as session]
            [com.zihao.my-agent-missionary.agent-definition :as definition]
            [com.zihao.my-agent-missionary.host-test :as fixture]
            [com.zihao.my-agent-missionary.service-test :refer [await!]]
            [com.zihao.my-agent-missionary.spaces :as spaces]
            [com.zihao.my-agent-missionary.spaces.execution :as execution]
            [com.zihao.my-agent-missionary.spaces.store :as store]
            [com.zihao.my-agent-missionary.spaces.work :as work]
            [missionary.core :as m])
  (:import [dev.hegel Database Hegel Phase Reporter Settings TestCase]
           [java.util.function Consumer]))

(defn- error [f]
  (try (f) nil (catch clojure.lang.ExceptionInfo e (:code (ex-data e)))))

(defn- world [options f]
  (fixture/with-host options
    (fn [{:keys [host uid admin dir token]}]
      (let [db (session/open! (str dir "/server.sqlite"))
            model (get-in (fixture/request! host token :post "/api/providers" {:preset_id "minimax" :api_key "fixture"})
                          [:body :models 0 :id])
            {:keys [command!] :as api} (:spaces host)
            space (command! admin {:op :create-space :title "Site"})
            bot (:id (command! uid {:op :save-bot :settings {:name "Bob" :definition "shared" :model-id model}}))]
        (command! admin {:op :add-member :space space :member uid})
        (f {:db db :owner uid :viewer admin :space space :bot bot :model model :api api :host host
            :http (partial fixture/request! host token)
            :cmd (fn [user op args] (command! user (merge {:op op :space space} args)))})))))

(deftest avatars-follow-current-membership-and-ownership
  (world {}
    (fn [{:keys [api http cmd owner viewer bot space]}]
      (let [png (fn [w h]
                  (let [out (java.io.ByteArrayOutputStream.)]
                    (javax.imageio.ImageIO/write (java.awt.image.BufferedImage. w h 2) "png" out)
                    (.encodeToString (java.util.Base64/getEncoder) (.toByteArray out))))
            upload #(http :post "/api/spaces/avatars" (merge {:op "set-avatar" :kind "bot" :target bot} %))
            image (:avatar api)]
        (is (= 422 (:status (upload {:avatar "junk"}))))
        (is (= 422 (:status (upload {:avatar (png 512 511)}))))
        (is (= 422 (:status (upload {:avatar (png 513 513)}))))
        (is (= 403 (:status (upload {:kind "space" :target space :avatar (png 128 128)}))))
        (is (= :unknown_bot (error #(cmd viewer :set-avatar {:kind "bot" :target bot}))))
        (is (= 200 (:status (upload {:avatar (png 512 512)}))))
        (let [version (-> ((:workspace api) owner) :bots first :avatar)
              path (str "/api/spaces/avatars/" version)
              response (http :get path nil)]
          (is (= "image/webp" (get-in response [:headers "Content-Type"])))
          (is (= 512 (.getWidth (javax.imageio.ImageIO/read ^java.io.InputStream (:body response)))))
          (is (nil? (image viewer version)))
          (cmd owner :invite-bot {:bot bot})
          (is (bytes? (image viewer version)))
          (cmd viewer :remove-bot {:bot bot})
          (is (nil? (image viewer version)))
          (is (= 200 (:status (upload {:remove true}))))
          (is (= 404 (:status (http :get path nil)))))
        (let [created (http :post "/api/spaces/avatars" {:op "create-space" :title "Private" :avatar (png 200 200)})
              version (get-in ((:view api) owner (get-in created [:body :space])) [:space :avatar])]
          (is (bytes? (image owner version)))
          (is (nil? (image viewer version))))))))

(deftest memory-follows-the-bot-not-the-session-or-owner
  (let [open! spaces/open! collaboration (atom nil)
        agent {:id "shared" :prompt "test" :tools [memory/tool-definition]}]
    (with-redefs [spaces/open! #(reset! collaboration (open! %))]
      (world {:agent-definition agent}
        (fn [{:keys [owner bot space cmd model]}]
          (let [host @collaboration
                other (:id (cmd owner :save-bot {:settings {:name "Bob" :definition "shared" :model-id model}}))
                second-space (cmd owner :create-space {:title "Other"})
                config (fn [id kind group & [definition-id]]
                         (execution/resolve! host {:agent-id (or definition-id "shared")
                                                   :config {:model-id model :collaboration
                                                            {:owner owner :bot id :kind kind :space group}}}))
                handler #(get-in (execution/options host "session" %) [:server-tools "memory"])
                run! (fn [f code] (await! (f {} {:args {"code" code}})))
                query "(mapv first (mem/q '[:find ?s :where [?e :memory/id \"note\"] [?e :memory/content ?s]]))"
                private (handler (config bot :private nil))]
            (doseq [group [space second-space]] (cmd owner :invite-bot {:bot bot :space group}))
            (run! private "(mem/transact! [{:memory/id \"note\" :memory/content \"shared fact\" :memory/pinned? true}])")
            (doseq [cfg [(config bot :conversation space) (config bot :conversation second-space)
                         (config bot :sandbox nil)]]
              (is (re-find #"shared fact" (get-in cfg [:agent-definition :prompt])))
              (is (= "[\"shared fact\"]" (run! (handler cfg) query))))
            (is (= "[]" (run! (handler (config other :private nil)) query)))
            (is (= "[]" ((:evaluate (:memories host)) owner {} query)))
            (doseq [cfg [(config nil :sandbox nil) (config bot :private nil "router")]]
              (is (nil? (handler cfg)))
              (is (not (re-find #"shared fact" (get-in cfg [:agent-definition :prompt])))))
            (run! (handler (config bot :sandbox nil))
                  "(mem/transact! [{:memory/id \"note\" :memory/content \"work result\"}])")
            (is (= "[\"work result\"]" (run! private query)))
            (is (thrown-with-msg? Exception #"(not allowed|resolve symbol)" (run! private "(mem/threads {})")))
            (let [group (handler (config bot :conversation space))]
              (cmd owner :remove-bot {:bot bot})
              (cmd owner :invite-bot {:bot bot})
              (is (= :subscription_revoked (error #(run! group query)))))
            (cmd owner :save-bot {:bot bot :settings {:memory? false}})
            (is (= :memory_disabled (error #(run! private query))))
            (let [disabled (config bot :private nil)]
              (is (nil? (handler disabled)))
              (is (not (re-find #"work result" (get-in disabled [:agent-definition :prompt])))))))))))

(defn- provider [events]
  {:available? (fn [_ machine] (= "machine" machine)) :tools #{"bash"}
   :create! #(swap! events conj [:create (:thread %) (:provider %)])
   :destroy! #(swap! events conj [:destroy (:thread %)])
   :sleep! #(swap! events conj [:sleep (:thread %)])
   :resume! #(swap! events conj [:resume (:thread %)])
   :execute! (fn [lease operation _] (swap! events conj [operation (:thread lease)]) {:shared {:result "ok"}})})

(defn- connect-runner! [host owner]
  ((:report! ((:for-user (:catalogue host)) owner)) "r" {:directories ["/work"]})
  (let [token (Object.)]
    (runner/register! (:runners host) "r" {:token token :request-task (fn [_] (m/sp {:state :ok :skills []}))})
    #(runner/unregister! (:runners host) "r" token)))

(deftest personal-ticket-tools-follow-the-current-sharing-boundary
  (let [open! spaces/open! collaboration (atom nil)]
    (with-redefs [spaces/open! #(reset! collaboration (open! %))]
      (world {:sandbox (provider (atom []))}
        (fn [{:keys [owner bot host api cmd viewer]}]
          (connect-runner! host owner)
          (cmd owner :save-bot {:bot bot :settings {:definition "router"}})
          (cmd owner :invite-bot {:bot bot})
          (cmd owner :grant-compute {:space nil :machine "machine" :quota 1})
          (let [chat (:thread-id (await! ((:private-task api) owner bot)))
                work (:thread (cmd owner :create-sandbox {:bot-id bot :title "work"}))
                other (:thread-id (await! ((:create-task api) owner {:runner_id "r" :workdir "/work" :bot_id bot})))
                tasks (fn [id]
                        (let [config (get-in ((:metadata! (:product host)) owner id) [:metadata :config])]
                          (:server-tools (execution/options @collaboration id config))))
                frozen (tasks work)
                write! (fn [tools id args] (await! ((tools "item_write") {:turn 0 :round 0} {:id id :args args})))
                create #(write! (tasks chat) % {"op" "create" "title" "cost" "author" viewer})
                id (:item (create "a"))
                read! #(await! ((frozen "item_read") {} {:args {:item id}}))
                comment {:op "comment" :item id :body "first"}]
            (is (= id (:item (create "a"))))
            (is (not= id (:item (create "b"))))
            (is (= 2 (count (:rows (await! ((frozen "item_read") {} {:args {}}))))))
            (is (= 1 (:version (write! frozen "a" comment))))
            (let [question (:entry (write! (tasks other) "a" {:op "ask" :item id :body "go?"}))
                  activity (:activity (read!))]
              (is (= [chat work other] (mapv #(get-in % [:source :thread]) activity)))
              (is (every? #(and (= owner (:author %)) (= bot (get-in % [:source :bot]))) activity))
              (is (= :invalid_item (error #(write! frozen "b" {:op "answer" :item id :ref question :body "yes"}))))
              (let [edit {:op "edit" :item id :version 1 :title "costs" :description "p95" :labels []}]
                (is (= 2 (:version (write! frozen "c" edit))))
                (is (= "cost" (-> (read!) :activity last :previous :title)))
                (is (= :item_conflict (error #(write! (tasks other) "b" edit))))))
            (cmd owner :attach {:bot bot :thread work :share-history? true})
            (is (nil? (get (tasks work) "item_read")))
            (is (= :private_items_only (error read!)))
            (is (= :private_items_only (error #(write! frozen "d" comment))))
            (cmd owner :detach {:thread work})
            (is (= :private_items_only (error read!)))))))))

(deftest browser-commands-use-the-signed-in-actor-and-current-link
  (world {:sandbox (provider (atom []))}
    (fn [{:keys [http owner viewer cmd bot space model]}]
      (let [command #(http :post "/api/spaces/commands" %)
            read! #(http :post "/api/spaces/read" %)
            directory #(:body (http :get "/api/spaces" nil))
            own (:space (:body (command {:op "create-space" :title "New" :user_id viewer})))
            settings {:name "Other" :model_id model :definition "shared" :memory false :trigger "off"}
            id (:bot (:body (command {:op "save-bot" :settings settings})))]
        (is (string? id))
        (is (= 200 (:status (command {:op "add-member" :space own :member viewer}))))
        (is (= 200 (:status (command {:op "invite-bot" :space own :bot id}))))
        (is (= 422 (:status (command {:op "grant-compute" :space own}))))
        (command {:op "post" :space own :body "Hello" :actor {:bot bot} :user_id viewer})
        (is (= [owner] (mapv :author (:posts (:body (read! {:space own :after 0}))))))
        (cmd owner :invite-bot {:bot bot})
        (cmd owner :grant-compute {:space nil :machine "machine" :quota 1})
        (let [thread (:thread (cmd owner :create-sandbox {:bot-id bot :title "work"}))
              link {:op "attach" :space space :thread thread :share_history true}
              _ (command link)
              data (directory)
              generation (some #(when (= space (:id %)) (get-in % [:threads 0 :generation])) (:spaces data))
              target {:space space :thread thread :generation generation}]
          (is (= bot (get-in data [:threads 0 :bot])))
          (is (= thread (get-in (read! target) [:body :thread])))
          (command (assoc link :op "detach"))
          (command link)
          (is (= 404 (:status (read! target))))
          (cmd viewer :remove-member {:member owner})
          (is (= 404 (:status (read! {:space space}))))
          (is (= [own] (mapv :id (:spaces (directory))))))))))

(defn- subscribe [host uid resource params]
  ((get-in host [:product :flow-for]) {:user_id uid} [:rf.scope/global resource params]))

(deftest live-membership-delivers-history-then-only-new-posts-and-closes-on-revocation
  (world {}
    (fn [{:keys [host owner viewer space cmd]}]
      (let [rows (java.util.concurrent.LinkedBlockingQueue.)
            take! #(let [row (.poll rows 3 java.util.concurrent.TimeUnit/SECONDS)]
                     (if (instance? Throwable row) (throw row) row))
            watch! (fn [resource params]
                     ((m/reduce (fn [_ row] (.add rows row)) nil (subscribe host owner resource params))
                      identity #(.add rows (or (:code (ex-data %)) %))))
            stop-directory (watch! :spaces/directory {})]
        (try
          (is (= [space] (mapv :id (:spaces (take!)))))
          (dotimes [i 201] (cmd viewer :post {:body (str i)}))
          (let [stop-posts (watch! :spaces/posts {:space space})]
            (try
              (let [first-page (take!) tail (take!)]
                (is (= [:snapshot :delta] (mapv :kind [first-page tail])))
                (is (= (mapv str (range 201)) (mapv :body (concat (:posts first-page) (:posts tail))))))
              (cmd owner :post {:body "last"})
              (is (= ["last"] (mapv :body (:posts (take!)))))
              (cmd viewer :remove-member {:member owner})
              (let [events [(take!) (take!)]]
                (is (some #{:unknown_space} events))
                (is (some #(= [] (:spaces %)) events)))
              (is (= :unknown_space (error #(subscribe host owner :spaces/posts {:space space}))))
              (finally (stop-posts))))
          (finally (stop-directory)))))))

(deftest real-inbox-wakes-only-the-private-conversation-and-assigns-work
  (let [events (atom []) seen (atom [])
        model (fn [id {:keys [config]}]
                {:round-task
                 (fn [journal _]
                   (m/sp
                     (let [kind (get-in config [:collaboration :kind])
                           first? (not-any? #(= id (:id %)) @seen)
                           calls (when (and first? (= kind :conversation))
                                   [{:id "create" :name "spawn_thread" :args {"name" "login" "task" "check login"}}
                                    {:id "reply" :name "space_post" :args {"text" "checking"}}
                                    {:id "escape" :name "bash" :args {"command" "pwd"}}])]
                       (swap! seen conj {:id id :owner (:user-id config) :kind kind :input (mapv :text journal)})
                       {:model "test" :content [] :text "private reasoning" :tool-calls (vec calls)
                        :stop-reason (if calls "ToolUse" "Complete")})))})]
    (world {:sandbox (provider events) :model-options-for model}
      (fn [{:keys [owner viewer bot cmd space host db api]}]
        (cmd viewer :post {:body "old news"})
        (is (= :unknown_bot (error #(cmd viewer :invite-bot {:bot bot}))))
        (cmd owner :invite-bot {:bot bot})
        (cmd viewer :grant-compute {:machine "machine" :quota 1})
        (cmd viewer :post {:body "new work"})
        (is (fixture/until 4000 #(and (some (fn [r] (= :sandbox (:kind r))) @seen)
                                     (= 3 (count ((:history api) owner space 0))))) (pr-str @seen))
        (is (= ["old news" "new work" "checking"] (mapv :body ((:history api) owner space 0))))
        (is (= #{owner} (set (map :owner @seen))))
        (is (not (re-find #"old news" (pr-str @seen))))
        (is (empty? (session/summaries db viewer)))
        (let [thread (:thread (first (:threads ((:view api) viewer space))))]
          (is (= [[:create thread viewer]] @events))
          (is (= [thread] (keys (session/summaries db owner))))
          (when thread
            (is (= :session_not_found (error #(await! ((:submit-task (:product host)) viewer thread {:text "stop"})))))
            (is (= ["check login"] (get-in ((:shared api) viewer space thread) [:turns 0 :messages])))
            (let [actor (store/subscription db space bot)
                  receipt {:kind :agent :user-id owner :session-id thread :text "late"
                           :actor actor :from-thread (:session actor) :link-generation (:generation (store/link db thread))}
                  send! #(await! (work/send-task {:db db :sessions (:sessions host)} actor "login" "extra"))]
              (is (some? (:ref (send!))))
              (let [first-view (promise) end (promise)
                    cancel ((m/reduce (fn [_ v] (deliver first-view v)) nil
                                      (subscribe host viewer :spaces/work (store/link db thread)))
                            #(deliver end %) #(deliver end (:code (ex-data %))))]
                (try
                  (is (= thread (:thread (deref first-view 2000 nil))))
                  (cmd owner :detach {:thread thread})
                  (is (= :unknown_thread (deref end 2000 :timeout)))
                  (finally (cancel))))
              (is (= :unknown_thread (error send!)))
              (is (= :unknown_thread (error #((:shared api) viewer space thread))))
              (is (= :history_confirmation_required (error #(cmd owner :attach {:thread thread}))))
              (cmd owner :attach {:thread thread :share-history? true})
              (is (= :unknown_thread (error #(subscribe host viewer :spaces/work
                                               {:space space :thread thread :generation (:link-generation receipt)}))))
              (is (= :unknown_thread (error #(await! ((:send-message! (:sessions host)) receipt)))))
              (is (some? (:ref (send!))))
              (cmd viewer :remove-member {:member owner})
              (is (= :subscription_revoked (error send!)))
              (is (empty? (:threads ((:view api) viewer space)))))))))))

(deftest sleeping-work-resumes-only-in-the-original-sandbox
  (let [events (atom [])
        model (fn [_ _]
                {:round-task
                 (fn [journal _]
                   (m/sp
                     (let [calls (if (= 1 (count journal))
                                   [{:id "run" :name "bash" :args {"command" "private-argument"}}] [])]
                       {:model "test" :content [] :text "result" :tool-calls calls
                        :stop-reason (if (seq calls) "ToolUse" "Complete")})))})]
    (world {:agent-definition (assoc definition/definition :id "shared")
            :sandbox (assoc (provider events) :idle-ms 0) :model-options-for model}
      (fn [{:keys [owner viewer bot cmd space api host]}]
        (cmd owner :invite-bot {:bot bot})
        (cmd owner :grant-compute {:space nil :machine "machine" :quota 1})
        (let [create #(cmd owner :create-sandbox {:bot-id bot :title "work"})
              thread (:thread (create))]
          (is (= :compute_unavailable (error create)))
          (cmd owner :attach {:thread thread :share-history? true})
          ((:sleep-idle! api))
          ((:sleep-idle! api))
          (let [updated (promise)
                cancel ((m/reduce (fn [_ view]
                                    (when (seq (get-in view [:turns 0 :rounds 0 :tools 0 :result]))
                                      (deliver updated view))) nil
                          (subscribe host viewer :spaces/work
                                     (assoc (first (:threads ((:view api) viewer space))) :space space)))
                        identity #(deliver updated %))]
            (try
              (await! ((:submit-task (:product host)) owner thread {:text "check"}))
              (let [view (deref updated 3000 nil)]
                (is (= [[:create thread owner] [:sleep thread] [:resume thread] ["bash" thread]] @events))
                (is (= "ok" (get-in view [:turns 0 :rounds 0 :tools 0 :result]))
                    (pr-str ((:shared api) viewer space thread)))
                (is (not (re-find #"private-argument" (pr-str view)))))
              (finally (cancel)))))))))

(deftest revoke-during-allocation-reclaims-the-lease
  (let [events (atom []) revoke (atom nil) engine (provider events)]
    (world {:sandbox (assoc engine :create! (fn [lease] ((:create! engine) lease) (@revoke)))}
      (fn [{:keys [db owner cmd bot]}]
        (let [machine {:space nil :machine "machine"}]
          (cmd owner :grant-compute (assoc machine :quota 1))
          (reset! revoke #(cmd owner :grant-compute (assoc machine :quota 0)))
          (is (= :compute_revoked (error #(cmd owner :create-sandbox {:bot-id bot :title "test"}))))
          (is (= [:create :destroy] (mapv first @events)))
          (is (empty? (session/summaries db owner))))))))

(deftest bot-private-thread-pins-definition-and-never-becomes-shareable
  (world {}
    (fn [{:keys [owner viewer bot cmd host api http]}]
      (let [create #(await! ((:private-task api) % bot))
            a (get-in (http :post "/api/spaces/private" {:bot bot}) [:body :thread-id])
            directory (:agent-directory host)
            b (:id ((:create! directory) owner {:name "Other" :prompt "Other." :tool_ids []}))
            agent #(get-in ((:metadata! (:product host)) owner %) [:metadata :agent-id])]
        (let [workspace (:body (http :get "/api/spaces" nil))
              read-chat #(get-in (http :post "/api/spaces/read" {:bot bot :thread a}) [:body :turns])]
          (is (nil? (get-in ((:metadata! (:product host)) owner a) [:metadata :binding])))
          (is (empty? (:rows (await! ((:list-threads! (:sessions host)) owner {})))))
          (is (= "private" (get-in workspace [:threads 0 :kind])))
          (is (= 202 (:status (http :post (str "/api/sessions/" a "/messages") {:text "private hello"}))))
          (is (fixture/until 3000 #(= ["private hello"] (:messages (first (read-chat)))))))
        (is (= :unknown_bot (error #(create viewer))))
        (is (= :sandbox_unavailable (error #(cmd owner :create-sandbox {:bot-id bot :title "isolated"}))))
        (is (= :ineligible_thread (error #(cmd owner :attach {:thread a :share-history? true}))))
        (cmd owner :save-bot {:bot bot :settings {:definition b :name "New Bob"}})
        (is (= :agent_in_use (error #((:delete! directory) owner b))))
        (is (= "shared" (agent a)))
        (is (= a (:thread-id (create owner))))
        (is (= "New Bob" (get-in ((:metadata! (:product host)) owner a) [:summary :title])))
        (is (= :private_chat (error #(await! ((:rename-task (:product host)) owner a "task")))))
        (is (= :private_chat (error #((:archive! (:product host)) owner a true))))))))

(deftest legacy-native-chat-reopens-without-its-runner
  (world {}
    (fn [{:keys [db owner bot model api host]}]
      ((:create! (:sessions host)) "legacy"
       {:user-id owner :agent-id "shared" :runner-id "offline" :workdir "/old" :title "Old task"
        :config {:user-id owner :model-id model :creation-context {:agents-md "old repo"}
                 :collaboration {:kind :private :owner owner :bot bot}}})
      (store/upgrade-private-chats! db)
      (store/upgrade-private-chats! db)
      (let [{:keys [metadata summary]} ((:metadata-for (:sessions host)) owner "legacy")]
        (is (= "legacy" (:thread-id (await! ((:private-task api) owner bot)))))
        (is (= "Bob" (:title summary)))
        (is (:hidden? summary))
        (is (nil? (:binding metadata)))
        (is (nil? (get-in metadata [:config :creation-context])))))))

(deftest retired-server-work-opens-as-history-only
  (world {}
    (fn [{:keys [host owner model]}]
      (let [{:keys [sessions product]} host]
        ((:create! sessions) "old-work"
         {:user-id owner :agent-id "shared" :title "Previous work"
          :config {:user-id owner :model-id model :collaboration {:kind :server :owner owner}}})
        (is (true? (get-in ((:metadata! product) owner "old-work") [:metadata :config :read-only?])))
        (is (some? (:signal ((:session-for! sessions) "old-work"))))
        (is (= :session_read_only (error #(await! ((:submit-task product) owner "old-work" {:text "continue"})))))))))

(deftest tutor-can-delegate-a-native-lesson-without-replacing-its-identity
  (let [open! spaces/open! collaboration (atom nil)
        rounds (atom 0)
        ask (fn [_ _]
              (if (= 1 (swap! rounds inc))
                (m/sp {:content [] :stop-reason "ToolUse"
                       :tool-calls [{:id "quiz" :name "ask_user_question"
                                     :args {"kind" "free-text" "prompt" "What does the interface hide?"}}]})
                (m/sp {:content [] :text "Done" :stop-reason "Complete" :tool-calls []})))]
    (with-redefs [spaces/open! #(reset! collaboration (open! %))]
      (world {:model-options-for (fn [_ _] {:round-task ask})}
        (fn [{:keys [owner viewer bot host api model http db]}]
          (let [disconnect! (connect-runner! host owner)
                parent (:thread-id (await! ((:private-task api) owner bot)))
                config #(get-in ((:metadata! (:product host)) owner %) [:metadata :config])
                tasks #(:server-tools (execution/options @collaboration % (config %)))
                save #(http :post "/api/spaces/commands"
                            {:op "save-bot" :bot bot
                             :settings {:name "Tutor" :model_id model :trigger "all" :soul "Socratic"
                                        :prompt "Coordinate lessons" :tool_ids %}})
                create #(http :post "/api/sessions" (merge {:runner_id "r" :workdir "/work" :bot_id bot} %))]
            (is (= 422 (:status (save ["invented_tool"]))))
            (is (= 200 (:status (save ["list_sessions" "list_propositions" "spawn_thread" "memory"]))))
            (is (contains? (await! (((tasks parent) "list_sessions") {} {})) :sessions))
            (is (nil? (get (tasks parent) "ask_user_question")))
            (is (= :unknown_bot (error #(await! ((:create-task api) viewer {:bot_id bot :runner_id "r" :workdir "/work"})))))
            (doseq [request [{:environment "server" :model_id model} {:bot_id bot} {:bot_id bot :environment "server"}]]
              (is (<= 400 (:status (http :post "/api/sessions" request)) 499)))
            (let [manual (get-in (create {}) [:body :session_id])
                  lesson (get-in (create {:agent_id "learn-teach"}) [:body :session_id])
                  result (await! (((tasks parent) "spawn_thread") {}
                                  {:args {:name "Lesson" :task "Teach abstraction" :agent_id "learn-teach"
                                          :runner "r" :workdir "/work"}}))
                  child (:id ((:session-by-handle (:sessions host)) owner (get-in result [:ref :thread])))]
              (is (fixture/until 3000 #(get-in (session/load-session db child)
                                               [:state :turns 0 :rounds 0 :tool-calls "quiz"])))
              (disconnect!)
              (is (= 200 (:status (http :post (str "/api/sessions/" child "/answers")
                                        {:turn_id 0 :round_id 0 :tool_id "quiz"
                                         :answer {:free_text "Representation"}}))))
              (is (fixture/until 3000 #(= 2 @rounds)))
              (is (re-find #"Coordinate lessons" (get-in (config manual) [:agent-definition :prompt])))
              (doseq [id [lesson child]]
                (let [{:keys [collaboration workflow-kind agent-definition]} (config id)]
                  (is (= [bot :native "learn-teach"] [(:bot collaboration) (:kind collaboration) workflow-kind]))
                  (is (re-find #"Socratic" (:prompt agent-definition)))
                  (is (not (re-find #"Coordinate lessons" (:prompt agent-definition))))
                  (is (not (contains? (tasks id) "memory")))
                  (is (contains? (tasks id) "ask_user_question"))
                  (is (= {:roadmap nil} (await! (((tasks id) "read_learning_roadmap") {} {}))))))
              (connect-runner! host owner)
              (let [spawn (fn [from args]
                            (let [result (await! (((tasks from) "spawn_thread") {}
                                                  {:args (merge {:name "Work" :task "Check"} args)}))]
                              (:id ((:session-by-handle (:sessions host)) owner (get-in result [:ref :thread])))))
                    target {:runner "r" :workdir "/work"}
                    normal (config (spawn parent target))
                    self (spawn parent (assoc target :agent_id (str "bot:" bot)))
                    nested (spawn self {:agent_id (str "bot:" bot)})]
                (is (= :invalid_request (error #(spawn parent {}))))
                (is (= :invalid_request (error #(spawn self {:environment "server"}))))
                (is (= "/work" (get-in (config nested) [:collaboration :workdir])))
                ;; The fixture registers its Normal definition under "shared".
                (is (= "shared" (get-in normal [:agent-definition :id])))
                (is (= bot (get-in normal [:collaboration :bot])))
                (is (re-find #"Socratic" (get-in normal [:agent-definition :prompt])))
                (is (not (re-find #"Coordinate lessons" (get-in normal [:agent-definition :prompt]))))
                (is (re-find #"Coordinate lessons" (get-in (config self) [:agent-definition :prompt])))
                (is (= :delegation_depth_limit (error #(spawn nested {}))))
                (dotimes [_ 3] (spawn self {}))
                (is (= :delegation_child_limit (error #(spawn self {})))))
              (is (= 200 (:status (save []))))
              (is (empty? (tasks manual)))
              (is (contains? (tasks child) "ask_user_question")))))))))

(deftest deleted-work-neither-breaks-listing-nor-reserves-a-slot
  (let [open! spaces/open! collaboration (atom nil)]
    (with-redefs [spaces/open! #(reset! collaboration (open! %))]
      (world {}
        (fn [{:keys [api owner bot host db]}]
          (connect-runner! host owner)
          (let [create #(await! ((:create-task api) owner {:bot_id bot :runner_id "r" :workdir "/work"
                                                          :agent_id "router" :parent_session_id %}))
                root (:thread-id (create nil))
                parent (:thread-id (create root))
                children (vec (repeatedly 4 #(create parent)))
                deleted (:thread-id (first children))
                survivor (:thread-id (second children))
                config (get-in ((:metadata! (:product host)) owner parent) [:metadata :config])
                list! (get-in (execution/options @collaboration parent config) [:server-tools "list_threads"])
                remove! (:delete! (:sessions host))]
            (remove! owner deleted)
            (is (nil? (store/one db "SELECT 1 FROM space_private_work WHERE child=?" deleted)))
            (is (nil? (store/one db "SELECT 1 FROM space_bot_threads WHERE thread=?" deleted)))
            ;; Reproduce an old database where the deleted child's route survived.
            (store/one db "INSERT INTO space_private_work VALUES (?,?)" deleted parent)
            (is (= (set (map :handle (rest children))) (set (map :handle (:rows (await! (list! {} {})))))))
            (is (:thread-id (create parent)))
            (is (= :delegation_child_limit (error #(create parent))))
            (remove! owner parent)
            (is (nil? (store/one db "SELECT 1 FROM space_private_work WHERE child=? OR parent=?" parent parent)))
            ;; Stale ancestors must not consume the surviving Thread's depth budget.
            (store/one db "INSERT INTO space_private_work VALUES (?,?), (?,?)" survivor parent parent root)
            (is (:thread-id (create survivor)))))))))

(deftest private-work-is-scoped-to-the-assigning-chat
  (let [open! spaces/open! collaboration (atom nil)]
    (with-redefs [spaces/open! #(reset! collaboration (open! %))]
      (world {:sandbox (provider (atom []))}
        (fn [{:keys [owner bot host api cmd]}]
          (cmd owner :save-bot {:bot bot :settings {:definition "router"}})
          (let [{parent :thread-id handle :handle} (await! ((:private-task api) owner bot))
                tasks (fn [id]
                        (let [config (get-in ((:metadata! (:product host)) owner id) [:metadata :config])]
                          (:server-tools (execution/options @collaboration id config))))
                invoke (fn [id tool args] (await! (((tasks id) tool) {} {:args args})))
                spawn #(get-in (invoke parent "spawn_thread" (merge {:name "task" :task "check"} %)) [:ref :thread])
                lookup #((:session-by-handle (:sessions host)) owner %)]
            (is (empty? (:native (invoke parent "list_environments" {}))))
            (is (not-any? #{"bash" "read_file"} (get-in ((:metadata! (:product host)) owner parent)
                                                         [:metadata :config :agent-definition :tool-ids])))
            (connect-runner! host owner)
            (is (= :invalid_directory (error #(spawn {:runner "r" :workdir "/other"}))))
            (cmd owner :grant-compute {:space nil :machine "machine" :quota 1})
            (let [native (lookup (spawn {:runner "r" :workdir "/work"}))
                  sandbox (lookup (spawn {:machine "machine"}))]
              (is (= "/work" (:workdir native)))
              (is (= ["shared" "shared"] (mapv :agent-id [native sandbox])))
              (is (= #{(:handle native) (:handle sandbox)} (set (map :handle (:rows (invoke parent "list_threads" {}))))))
              (is (= handle (get-in (invoke (:id native) "send_message" {:to handle :text "done"}) [:ref :thread])))
              (is (= :unknown_thread (error #(invoke (:id native) "send_message" {:to (:handle sandbox) :text "wrong"}))))
              (is (= (:handle sandbox) (get-in (invoke parent "read_thread" {:thread (:handle sandbox)}) [:ref :thread])))
              (cmd owner :invite-bot {:bot bot})
              (cmd owner :attach {:thread (:id sandbox) :share-history? true})
              (is (nil? (get (tasks (:id sandbox)) "send_message")))
              (cmd owner :detach {:thread (:id sandbox)})
              (is (= :unknown_thread (error #(invoke parent "send_message" {:to (:handle sandbox) :text "private"})))))))))))

(deftest generated-revocations-and-rejoins
  (world {:sandbox (provider (atom []))}
    (fn [{:keys [owner viewer cmd space bot api db]}]
      (cmd owner :grant-compute {:space nil :machine "machine" :quota 1})
      (let [thread (:thread (cmd owner :create-sandbox {:bot-id bot :title "preview"}))
            other (cmd viewer :create-space {:title "Other"})
            _ (cmd viewer :add-member {:space other :member owner})
            _ (cmd owner :invite-bot {:space other :bot bot})
            coverage (atom #{})
            run (fn [^TestCase tc]
                  (cmd viewer :add-member {:member owner})
                  (cmd owner :invite-bot {:bot bot})
                  (cmd owner :attach {:thread thread :share-history? true})
                  (let [prior (store/subscription db space bot)
                        op (nth [:remove-bot :remove-member :detach] (.generateInteger tc 0 2))
                        actions (vec (repeatedly (.generateInteger tc 1 5)
                                       #(nth [:wrong-space :second-link :viewer-detach :unrelated]
                                             (.generateInteger tc 0 3))))
                        trace (conj actions op :read :rejoin)]
                    (doseq [action actions]
                      (let [expected ({:wrong-space :unknown_thread :second-link :already_linked
                                       :viewer-detach :session_not_found} action)
                            actual (error #(case action
                                             :wrong-space ((:shared api) viewer other thread)
                                             :second-link (cmd owner :attach {:space other :thread thread :share-history? true})
                                             :viewer-detach (cmd viewer :detach {:thread thread})
                                             :unrelated (cmd viewer :create-space {:title "unrelated"})))]
                        (when-not (and (= expected actual) (= thread (:thread ((:shared api) viewer space thread))))
                          (throw (ex-info "Unexpected access change" {:trace trace :action action
                                                                      :expected expected :actual actual})))
                        (swap! coverage conj action)))
                    (cmd owner op {:member owner :bot bot :thread thread})
                    (when-not (and (= :unknown_thread (error #((:shared api) viewer space thread)))
                                   (nil? (store/link db thread)))
                      (throw (ex-info "Old link survived" {:trace trace})))
                    (cmd viewer :add-member {:member owner})
                    (cmd owner :invite-bot {:bot bot})
                    (let [current (store/subscription db space bot)]
                      (when-not (and (= (:session prior) (:session current))
                                     (or (= op :detach) (not= (:generation prior) (:generation current)))
                                     (empty? (:threads ((:view api) viewer space))))
                        (throw (ex-info "Rejoin restored authority" {:trace trace}))))
                    (swap! coverage conj op)))
            report (Hegel/run (reify Consumer
                                (accept [_ tc]
                                  ;; Hegel may replay a failure to check reproducibility.
                                  (try (run tc)
                                       (finally
                                         (when-let [link (store/link db thread)]
                                           (cmd owner :detach {:space (:space link) :thread thread}))))))
                              (-> (Settings.) (.database (Database/disabled)) (.seed 42) (.testCases 15)
                                  (.phases (into-array Phase [Phase/GENERATE]))) (Reporter/silent))]
        (is (.passed report) (str "seed=42 " (some-> report .failures first .exception ex-data)))
        (is (= #{:remove-bot :remove-member :detach :wrong-space :second-link :viewer-detach :unrelated}
               @coverage))))))
