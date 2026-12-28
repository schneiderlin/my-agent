(ns com.zihao.my-agent-missionary.service-test
  (:require [clojure.test :refer [deftest is testing]]
            [clojure.java.io :as io]
            [clojure.test.check.clojure-test :refer [defspec]]
            [clojure.test.check.generators :as gen]
            [clojure.test.check.properties :as prop]
            [missionary.core :as m]
            [com.zihao.agent-flow.flow-transport-test :as wire]
            [com.zihao.agent-flow.interface :as flow]
            [com.zihao.my-agent-missionary.agent-definition :as agents]
            [com.zihao.my-agent-missionary.media :as media]
            [com.zihao.my-agent-missionary.service :as product]
            [com.zihao.agent-runner-server.interface :as runner]
            [com.zihao.agent-session.chat :as chat-index]
            [com.zihao.agent-session.interface :as session]
            [com.zihao.agent-session-state.interface :as state]
            [com.zihao.agent-session-state.interface.chat :as chat])
  (:import [java.nio.file Files]
           [java.nio.file.attribute FileAttribute]))

(defn await! [task]
  (let [done (promise) cancel (task #(deliver done [:ok %]) #(deliver done [:error %]))
        [status value] (deref done 5000 [:timeout nil])]
    (case status :ok value :error (throw value)
          (do (cancel) (throw (ex-info "Test task timed out" {}))))))

(defn with-product [f]
  (let [dir (.toFile (Files/createTempDirectory "product-service" (make-array FileAttribute 0)))
        path (str (io/file dir "server.sqlite"))
        skill-root (io/file dir "server-skills")
        db (session/open! path) runners (atom {})
        media (media/service db) catalogue (runner/catalogue-service db runners)
        directory (agents/directory db (assoc agents/definition :id "shared"))
        sessions (session/service path
                   (fn [_ _] {:round-task (fn [_ _] (m/sp {:model "test" :content [] :text "done" :tool-calls []}))}))
        service (product/service
                  {:sessions sessions :catalogue catalogue :runners runners :media media
                   :freeze-model! (fn [uid model effort]
                                    {:user-id uid :model-id model :name "Kimi" :remote-model "kimi-remote"
                                     :effort effort :supports-images true
                                     :context-window 100000 :max-output-tokens 10000})
                   :skill-root (str skill-root)
                   :resolve-agent! (:resolve! directory)})]
    (try (f {:service service :sessions sessions :catalogue catalogue :runners runners :media media :db db :dir dir
             :directory directory :skill-root skill-root})
         (finally ((:shutdown! sessions)) ((:shutdown! catalogue))
                  (doseq [file (reverse (file-seq dir))] (io/delete-file file))))))

(defn write-skill!
  "One Server-owned skill package, as an administrator would place it."
  [root package name description]
  (let [dir (io/file root package)]
    (.mkdirs dir)
    (spit (io/file dir "SKILL.md")
          (str "---\nname: " name "\ndescription: " description "\n---\n\nbody of " name "\n"))))

(defn connect-runner! [{:keys [catalogue runners]} response]
  ((:report! ((:for-user catalogue) "alice")) "r" {:directories ["/work"]})
  (runner/register! runners "r"
    {:token (Object.) :request-task (fn [_] (m/sp response))}))

(defn- runner-context-reply
  "The `:context` answer a Runner sends, in the shape its producer answers
   (`my-agent-runner.runtime/local-context`: the AGENTS.md file it read, the shell
   instructions it offers, the skills it found). A reply the Server cannot
   describe is a Runner it does not understand, so this copy is the one to fix
   first when that shape changes."
  [content]
  {:state :ok
   :agents_md (when content {:path "/work/AGENTS.md" :content content})
   :shell_instructions nil
   :skills []})

(deftest creation-freezes-context-without-starting-or-crossing-ownership
  (with-product
    (fn [{:keys [service db] :as fixture}]
      (connect-runner! fixture (assoc (runner-context-reply "root guidance")
                                      :skills [{:name "s" :path "/skill"}]))
      (let [id (:session_id (await! ((:create-task service) "alice"
                                      {:model_id "m" :effort "high" :runner_id "r" :workdir "/work"})))
            metadata (:metadata ((:metadata! service) "alice" id))]
        (is (= {:path "/work/AGENTS.md" :content "root guidance"}
               (get-in metadata [:config :creation-context :agents-md]))
            "the frozen context keeps the file the Runner read, not only its text")
        (is (= "high" (get-in metadata [:config :effort])))
        (is (empty? (get-in (session/load-session db id) [:state :turns])))
        (doseq [operation [#((:metadata! service) "bob" id)
                           #((:flow-for service) "bob" [:any :agent/session {:session-id id}])
                           #(await! ((:cancel-task service) "bob" id 0))]]
          (is (= :session_not_found
                 (try (operation) (catch clojure.lang.ExceptionInfo e (:code (ex-data e)))))))))))

(deftest a-client-cannot-declare-who-created-a-thread
  (with-product
    (fn [{:keys [service] :as fixture}]
      (connect-runner! fixture {:state :ok})
      (let [id (:session_id (await! ((:create-task service) "alice"
                                     {:model_id "m" :runner_id "r" :workdir "/work"
                                      :parent-session-id "someone" :forked? true})))
            record ((:metadata! service) "alice" id)]
        (is (nil? (:parent-session-id (:summary record)))
            "the parent edge belongs to spawn_thread, not to a create request")
        (is (false? (:forked? (:summary record))))))))

(deftest new-server-skills-join-the-original-runner-catalog
  (with-product
    (fn [{:keys [service skill-root] :as fixture}]
      (write-skill! skill-root "alpha" "shared-name" "Server copy, never used")
      (connect-runner! fixture
                       {:state :ok
                        :skills [{:name "shared-name" :description "Runner owns it"
                                  :path "/work/.agents/skills/shared/SKILL.md"
                                  :scope "repo" :source "repo-agents-skills"}
                                 {:name "repo-only" :description "Repo only"
                                  :path "/work/.agents/skills/repo/SKILL.md"
                                  :scope "repo" :source "repo-agents-skills"}]})
      (doseq [agent-id [nil "router"]]
        (testing (or agent-id "default Agent")
          (let [id (:session_id (await! ((:create-task service) "alice"
                                         {:model_id "m" :runner_id "r" :workdir "/work" :agent_id agent-id})))
                _ (write-skill! skill-root "beta" "server-guide" "Server guide")
                config (get-in (:metadata ((:metadata! service) "alice" id)) [:config])
                skills (get-in config [:creation-context :skills])]
            (testing "runner rows keep their order and the surviving server row is appended"
              (is (= ["shared-name" "repo-only" "server-guide"] (mapv :name skills))))
            (testing "the colliding server package never reaches the session"
              (is (= [nil nil "beta"] (mapv :package skills)))
              (is (= ["repo" "repo" "server"] (mapv :scope skills))))
            (testing "the load tool is frozen because a server row survived"
              (is (= ["load_skill"]
                     (filterv #{"load_skill"} (mapv :name (get-in config [:agent-definition :tools]))))))))))))

(deftest creation-without-server-skills-freezes-no-skill-tool
  (with-product
    (fn [{:keys [service] :as fixture}]
      (connect-runner! fixture {:state :ok :skills []})
      (doseq [agent-id [nil "router"]]
        (testing (or agent-id "default Agent")
          (let [id (:session_id (await! ((:create-task service) "alice"
                                         {:model_id "m" :runner_id "r" :workdir "/work" :agent_id agent-id})))
                config (get-in (:metadata ((:metadata! service) "alice" id)) [:config])]
            (is (not-any? #{"load_skill"} (mapv :name (get-in config [:agent-definition :tools]))))
            (is (= [] (get-in config [:creation-context :skills])))))))))

(deftest rejected-context-does-not-create-half-session
  (with-product
    (fn [{:keys [service db] :as fixture}]
      (connect-runner! fixture {:state :rejected :error {:code "cannot_read_context"}})
      (is (= :runner_query_failed
             (try (await! ((:create-task service) "alice" {:model_id "m" :runner_id "r" :workdir "/work"}))
                  (catch clojure.lang.ExceptionInfo e (:code (ex-data e))))))
      (is (empty? (session/summaries db "alice"))))))

(deftest freehand-extends-normal-with-private-context-tools
  (with-product
    (fn [{:keys [db]}]
      (let [{:keys [resolve! list!]} (agents/directory db agents/definition)
            normal (resolve! "alice" "normal")
            freehand (resolve! "alice" "freehand")
            context-tools #{"read_context" "edit_context"}]
        (is (= :freehand-v1 (:execution-strategy freehand)))
        (is (= (into (set (:tool-ids normal)) context-tools) (set (:tool-ids freehand))))
        (is (not-any? context-tools (:tool-ids normal)))
        (is (not-any? context-tools (map :id (:tools (list! "alice")))))))))

(deftest creation-selects-and-freezes-the-agent-independently-of-the-model
  (with-product
    (fn [{:keys [service db] :as fixture}]
      (connect-runner! fixture {:state :ok :skills []})
      (let [input {:model_id "m" :runner_id "r" :workdir "/work"}
            create-config (fn [extra]
                            (let [id (:session_id (await! ((:create-task service) "alice" (merge input extra))))]
                              (:metadata ((:metadata! service) "alice" id))))
            tutor (create-config {:agent_id "learn-teach"})
            normal (create-config {:workflow_kind "learn-teach"})]
        (is (= "learn-teach" (:agent-id tutor)))
        (is (= "learn-teach" (get-in tutor [:config :workflow-kind])))
        (is (= "m" (get-in tutor [:config :model-id])))
        (is (contains? (set (map :name (get-in tutor [:config :agent-definition :tools])))
                       "ask_user_question"))
        (is (not= (get-in normal [:config :agent-definition :prompt])
                  (get-in tutor [:config :agent-definition :prompt])))
        (is (= "shared" (:agent-id normal)))
        (is (= "default" (get-in normal [:config :workflow-kind])))
        (is (not-any? #{"ask_user_question"}
                      (mapv :name (get-in normal [:config :agent-definition :tools])))
            "the workflow tool belongs to the tutor only")
        (is (= (:config normal) (:config (create-config {:agent_id "shared"})))))
      (let [before (session/summaries db "alice")]
        (doseq [agent ["unknown" "" {:prompt "client-owned"}]]
          (is (= {:status 422 :code :invalid_agent}
                 (try (await! ((:create-task service) "alice"
                               {:model_id "m" :runner_id "r" :workdir "/work" :agent_id agent}))
                      (catch clojure.lang.ExceptionInfo e (select-keys (ex-data e) [:status :code]))))))
        (is (= before (session/summaries db "alice")))))))

(deftest customized-agent-edits-reach-existing-threads-and-references-block-deletion
  (with-product
    (fn [{:keys [service directory] :as fixture}]
      (connect-runner! fixture {:state :ok :skills [{:name "repo-skill" :path "/work/SKILL.md"}]})
      (let [draft {:name "Reader" :prompt "Explain the text." :tool_ids ["read_file"]}
            {:keys [id]} ((:create! directory) "alice" draft)
            request {:model_id "m" :runner_id "r" :workdir "/work" :agent_id id}
            create! #(-> ((:create-task service) "alice" request) await! :session_id)
            config #(get-in ((:metadata! service) "alice" %) [:metadata :config])
            original (create!)]
        (is (= ["read_file"] (mapv :name (get-in (config original) [:agent-definition :tools]))))
        ((:update! directory) "alice" id {:name "Reviewer" :prompt "Check the argument." :tool_ids []})
        (let [updated (create!)]
          (is (= (config original) (config updated)))
          (is (= ["Reviewer" "Check the argument." []]
                 ((juxt :name :prompt #(mapv :name (:tools %))) (:agent-definition (config updated)))))
          (is (empty? (get-in (config updated) [:creation-context :skills])))
          ((:delete! service) "alice" updated)
          ((:archive! service) "alice" original true)
          (is (= {:status 409 :code :agent_in_use}
                 (try ((:delete! directory) "alice" id)
                      (catch clojure.lang.ExceptionInfo e (select-keys (ex-data e) [:status :code])))))
          (is (= "Reviewer" (:name ((:resolve! directory) "alice" id))))
          ((:delete! service) "alice" original)
          ((:delete! directory) "alice" id))
        (is (= :invalid_agent
               (try (create!) (catch clojure.lang.ExceptionInfo e (:code (ex-data e))))))))))

(deftest selecting-a-model-replaces-only-the-account-catalogue-fields
  (with-product
    (fn [{:keys [sessions]}]
      (let [fixed {:agent-definition {:id "normal"} :creation-context {:skills []} :context-overhead-tokens 123}
            model {:model-id "next" :remote-model "remote" :supports-images false}
            service (product/service {:sessions sessions
                                      :freeze-model! (fn [uid id effort]
                                                       (is (= ["alice" "next"] [uid id]))
                                                       (cond-> model effort (assoc :effort effort)))})
            select! #(await! ((:select-model-task service) "alice" %1 {:model_id "next" :reasoning_effort %2}))]
        ((:create! sessions) "external" {:user-id "alice" :agent-id "normal"
                                         :config {:runtime {:kind :dsh :preset-id "standard"}}})
        (is (= :model_selection_unsupported
               (try (select! "external" nil) (catch clojure.lang.ExceptionInfo e (:code (ex-data e))))))
        ((:create! sessions) "local" {:user-id "alice" :agent-id "normal" :model-id "old"
                                      :config (assoc fixed :model-id "old" :name "Old" :reasoning-replay true)})
        (is (= {:ok true} (select! "local" "high")))
        (is (= "high" (get-in ((:metadata-for sessions) "alice" "local") [:metadata :config :effort])))
        (select! "local" nil)
        (let [{:keys [metadata summary]} ((:metadata-for sessions) "alice" "local")]
          (is (= (assoc fixed :model-id "next") (:config metadata)))
          (is (= ["next" "remote"] ((juxt :model-id :model-label) summary))))))))

(deftest creation-freezes-the-model-selection-into-the-session-row
  ;; The thread list needs the model for threads it never opened, so the frozen
  ;; selection travels in the summary row instead of a live session resource.
  (with-product
    (fn [{:keys [service db] :as fixture}]
      (connect-runner! fixture {:state :ok :skills []})
      (let [id (:session_id (await! ((:create-task service) "alice"
                                     {:model_id "m" :runner_id "r" :workdir "/work"})))
            summary (get (session/summaries db "alice") id)]
        (is (= {:model-id "m" :model-label "Kimi"}
               (select-keys summary [:model-id :model-label])))))))

(deftest frozen-model-label-prefers-the-user-facing-name
  (is (= "Kimi" (product/frozen-model-label {:name "Kimi" :remote-model "kimi-remote" :model-id "m"})))
  (is (= "kimi-remote" (product/frozen-model-label {:name nil :remote-model "kimi-remote" :model-id "m"})))
  (is (= "m" (product/frozen-model-label {:model-id "m"}))))

(deftest image-validation-precedes-queue-acceptance
  (with-product
    (fn [{:keys [service media db] :as fixture}]
      (connect-runner! fixture {:state :ok :skills []})
      (let [id (:session_id (await! ((:create-task service) "alice" {:model_id "m" :runner_id "r" :workdir "/work"})))
            foreign ((:upload! media) "bob" {:name "x.png" :media_type "image/png" :data_base64 "AQ=="})]
        (is (= :image_not_found
               (try (await! ((:submit-task service) "alice" id {:text "hi" :image_ids [(:id foreign)]}))
                    (catch clojure.lang.ExceptionInfo e (:code (ex-data e))))))
        (is (empty? (get-in (session/load-session db id) [:state :turns])))
        (let [own ((:upload! media) "alice" {:name "x.png" :media_type "image/png" :data_base64 "Ag=="})]
          (is (= {:accepted true} (await! ((:submit-task service) "alice" id {:image_ids [(:id own)]})))))))))

(deftest existing-dsh-thread-publishes-runner-image-capability
  (with-product
    (fn [{:keys [sessions runners]}]
      ((:create! sessions) "external" {:user-id "alice" :agent-id "normal" :runner-id "r"
                                         :workdir "/work" :config {:runtime {:kind :dsh :preset-id "standard"}}})
      (runner/register! runners "r"
        {:token (Object.)
         :request-task (fn [{:keys [op query]}]
                         (m/sp
                           (is (= :agent-capabilities op))
                           (is (= {:session_id "external" :workdir "/work" :preset_id "standard"} query))
                           {:state :ok :supports_images true}))})
      (let [product (product/service {:sessions sessions :runners runners})
            {:keys [flow]} ((:flow-for product) "alice" [:any :agent/chat {:session-id "external"
                                                                          :window {:anchor :tail :limit 1}}])]
        (is (true? (await! (m/reduce (fn [_ frame]
                                      (when (get-in frame [:session :metadata :config :supports-images])
                                        (reduced true)))
                                    nil flow))))))))

(deftest runner-rename-projects-confirmed-title-and-rejects-older-revisions
  (with-product
    (fn [{:keys [sessions runners]}]
      (let [product (product/service {:sessions sessions :runners runners})
            rename (fn [] (await! ((:rename-task product) "alice" "external" " New title ")))
            summary (fn [] (:summary ((:metadata! product) "alice" "external")))]
        ((:create! sessions) "external" {:user-id "alice" :agent-id "normal" :runner-id "r"
                                         :workdir "/work" :title "Original"
                                         :config {:runtime {:kind :dsh :preset-id "standard"}}})
        (is (= :runner_offline (try (rename) (catch clojure.lang.ExceptionInfo e (:code (ex-data e))))))
        (is (= "Original" (:title (summary))))
        (runner/register! runners "r"
          {:token (Object.)
           :request-task (fn [request]
                           (m/sp
                             (is (= {:op :agent-rename :query {:session_id "external" :preset_id "standard"
                                                               :workdir "/work" :title " New title "}}
                                    request))
                             {:state :ok :title "New title" :revision 12}))})
        (is (= {:updated true} (rename)))
        ((:rename-external! sessions) "alice" "external" "Late automatic title" 11)
        (is (= "New title" (:title (summary))))))))

(deftest retained-history-is-readable-but-rejects-every-write
  (with-product
    (fn [{:keys [service sessions db]}]
      ((:create! sessions) "legacy" {:user-id "alice" :title "Retained"
                                    :runner-id "offline" :workdir "/old"
                                    :config {:read-only? true}})
      (let [before (session/load-session db "legacy")
            writes [(fn [uid] (await! ((:submit-task service) uid "legacy" {:text "continue"})))
                    (fn [uid] (await! ((:cancel-task service) uid "legacy" 0)))
                    (fn [uid] (await! ((:retry-task service) uid "legacy" 0 0)))
                    (fn [uid] (await! ((:resume-task service) uid "legacy")))
                    (fn [uid] (await! ((:answer-task service) uid "legacy" {})))
                    (fn [uid] (await! ((:fork-task service) uid "legacy" {:mode "branch"})))
                    (fn [uid] (await! ((:fork-task service) uid "legacy" {:mode "regenerate"})))
                    (fn [uid] (await! ((:rename-task service) uid "legacy" "Changed")))
                    (fn [uid] (await! ((:select-model-task service) uid "legacy" {:model_id "new"})))
                    (fn [uid] (await! ((:generate-title-task service) uid "legacy")))
                    (fn [uid] ((:archive! service) uid "legacy" true))
                    (fn [uid] ((:delete! service) uid "legacy"))]]
        (is (= "Retained" (get-in ((:metadata! service) "alice" "legacy") [:summary :title])))
        (is (some? ((:flow-for service) "alice" [:any :agent/session {:session-id "legacy"}])))
        (doseq [write writes
                [uid expected] [["alice" :session_read_only] ["bob" :session_not_found]]]
          (is (= expected (try (write uid)
                              (catch clojure.lang.ExceptionInfo e (:code (ex-data e)))))))
        (is (= before (session/load-session db "legacy")))
        (is (= #{"legacy"} (set (keys (session/summaries db "alice")))))))))

(defn- take-flow!
  "First transfer of one flow subscription, released afterwards."
  [signal]
  (let [subscription (signal (fn []) (fn []))]
    (try @subscription (finally (subscription)))))

(deftest user-message-index-pages-chat-rows-without-streaming-assistant-updates
  (let [id "fixture"
        state (m/store state/combine-session
                       {:turns {0 {:user-messages (mapv #(hash-map :text (str %)) (range 100))
                                   :rounds {0 {:text "answer"}}}
                                1 {:user-messages [{:text "  one\n\t two " :time 1700000000000
                                                    :source {:kind :agent :handle "worker" :thread-id "secret"}}
                                                   {:images [{:id "private"}]}]
                                   :external-items {"x" {:role :user :ordinal 0 :text (apply str (repeat 101 "🙂"))}}}}})
        index> (chat-index/index-signal id nil (flow/flow (m/signal state/combine-session state)))
        flow-for (:flow-for (product/service
                             {:sessions {:metadata-for (fn [uid _]
                                                        (if (= uid "owner") {:metadata {}}
                                                            (throw (ex-info "not found" {:code :session_not_found}))))
                                         :session-for! (constantly {:chat-index index>})}}))
        conn (wire/connect! (partial flow-for "owner"))
        key [:rf.scope/global :agent/user-message-index {:session-id id}]
        latest #(peek (wire/values conn 1))]
    (try
      (is (= :session_not_found (try (flow-for "other" key)
                                     (catch clojure.lang.ExceptionInfo e (:code (ex-data e))))))
      (wire/receive! conn (wire/subscribe 1 key))
      (let [{:keys [kind entries before?]} (latest)]
        (is (= [:snapshot true 100] [kind before? (count entries)]))
        (is (= [{:row-id (chat/user-id id 1 0) :position 101 :preview "one two" :image? false
                 :time 1700000000000 :source {:thread "worker"}}
                {:row-id (chat/user-id id 1 1) :position 102 :preview "" :image? true}
                {:row-id "fixture:external:1:x" :position 103 :preview (str (apply str (repeat 99 "🙂")) "…") :image? false}]
               (take-last 3 entries)))
        (let [older (take-flow! (flow-for "owner" (assoc-in key [2 :before] (:row-id (first entries)))))]
          (is (false? (:before? older)))
          (is (= ["0" "1" "2"] (mapv :preview (:entries older))))))
      (wire/complete! conn)
      (state {:turns {0 {:rounds {0 {:text " more"}}}}})
      (is (= 1 (count (wire/values conn 1))))
      (state {:pending-inputs [{:text "queued"}]})
      (is (= "queued" (:preview (peek (:entries (latest))))))
      (finally ((:cancel! conn)) (state)))))

(deftest chat-slot-opens-at-tail-and-catches-up-only-when-a-row-reenters
  (let [id "fixture"
        row (fn [turn] (chat/assistant-id id turn 0))
        state (m/store state/combine-session
                       {:turns (into {} (map (fn [n] [n {:rounds {0 {:text (str "body-" n)}}}])) (range 7))})
        index> (chat-index/index-signal id nil (flow/flow (m/signal state/combine-session state)))
        flow-for (:flow-for (product/service
                             {:sessions {:metadata-for (fn [uid _]
                                                        (if (= "owner" uid) {:metadata {:binding {:runner-id "test"}}}
                                                            (throw (ex-info "not found" {:code :session_not_found}))))
                                         :session-for! (constantly {:chat-index index>})}}))
        conn (wire/connect! (partial flow-for "owner"))
        key [:any :agent/chat {:session-id id :window {:anchor :tail :limit 3}}]
        look! (fn [anchor]
                (wire/receive! conn {:op :input :slot 2 :input {:anchor anchor :limit 3}}))
        latest #(peek (wire/values conn 2))]
    (try
      (is (= :session_not_found (try (flow-for "someone-else" key)
                                     (catch clojure.lang.ExceptionInfo e (:code (ex-data e))))))
      (wire/receive! conn (wire/subscribe 2 key))
      (let [initial (latest)]
        (is (= :snapshot (:kind initial)))
        (is (= (mapv row [4 5 6]) (get-in initial [:window :keys])))
        (is (= ["body-4" "body-5" "body-6"] (mapv #(get-in % [2 :data :content]) (:batch initial))))
        (is (not (contains? (:session initial) :turns))))
      (wire/complete! conn)
      (look! (row 2))
      (is (= (mapv row [1 2 3]) (get-in (latest) [:window :keys])))
      (wire/complete! conn)
      (state {:turns {6 {:rounds {0 {:text " +A"}}} 7 {:rounds {0 {:text "body-7"}}}}})
      (state {:turns {6 {:rounds {0 {:text " +B"}}}}})
      (is (= 8 (get-in (latest) [:window :total])) "The scrollbar learns that a row was added")
      (is (not (contains? (latest) :batch)) "Neither offscreen body is sent")
      (wire/complete! conn)
      (look! :tail)
      (let [value (latest) by-row (into {} (map (fn [[op id data]] [id [op data]])) (:batch value))]
        (is (= :delta (:kind value)) "Moving the window keeps the original slot and its baselines")
        (is (= (mapv row [5 6 7]) (get-in value [:window :keys])))
        (is (= [:patch [[:append :content " +A +B"]]]
               [(get-in by-row [(row 6) 0]) (get-in by-row [(row 6) 1 2])]))
        (is (= "body-7" (get-in by-row [(row 7) 1 :data :content])))
        (is (not (contains? by-row (row 5))) "Unchanged cached row is not resent"))
      (wire/complete! conn)
      (state {:turns {7 {:rounds {0 {:text "!"}}}}})
      (let [delta (latest)]
        (is (= #{:kind :batch} (set (keys delta)))
            "Streaming within the same window doesn't serialize the membership or metadata again")
        (is (= [[:append :content "!"]] (get-in delta [:batch 0 2 2]))))
      (finally ((:cancel! conn)) (state)))))

(deftest chat-statistics-cover-history-and-count-only-committed-usage
  (let [finish (fn [input output cached]
                 {:status :completed
                  :result {:usage {:input-tokens input :output-tokens output
                                   :cached-input-tokens cached}}})
        state (m/store state/combine-session
                       {:turns {0 {:rounds {0 (assoc (finish 10 2 10) :text "Old answer")}}
                                1 {:rounds {0 {:status :running :text "New answer"}}}}})
        index> (chat-index/index-signal "statistics" nil (flow/flow (m/signal state/combine-session state)))
        tail {:anchor :tail :limit 1}
        conn (wire/connect! (fn [_] (chat-index/observe index> {} tail)))
        latest #(peek (wire/values conn 1))
        statistics #(:statistics (:session (latest)))]
    (try
      (wire/receive! conn (wire/subscribe 1 [:any :agent/chat {:window tail}]))
      (is (= 1 (count (get-in (latest) [:window :keys]))))
      (is (= {:turns 2 :rounds 2 :total-tokens 12 :cache-hit 1.0} (statistics)))
      (wire/complete! conn)

      (state {:turns {1 {:rounds {0 {:reset? true :status :running}}}}
              :last-usage {:input-tokens 99 :output-tokens 8 :cached-input-tokens 0}})
      (is (= {:turns 2 :rounds 2 :total-tokens 12 :cache-hit 1.0} (statistics))
          "Retrying does not add a round and streamed usage does not enter the totals")
      (wire/complete! conn)

      (state {:turns {1 {:rounds {0 (finish 30 4 0)}}}})
      (is (= :delta (:kind (latest))))
      (is (= {:turns 2 :rounds 2 :total-tokens 46 :cache-hit 0.25} (statistics)))
      (wire/complete! conn)

      (state {:turns {1 {:rounds {1 (finish 20 1 nil)}}}})
      (is (= {:turns 2 :rounds 3 :total-tokens 67} (statistics))
          "An unreported cache count is not zero")
      (wire/complete! conn)

      (state {:turns {2 {:status :running :rounds {}}}})
      (is (= {:turns 3 :rounds 3 :total-tokens 67} (statistics))
          "A started turn updates the session summary even before it has a round")
      (finally ((:cancel! conn)) (state)))))

(deftest chat-statistics-aggregate-committed-external-usage
  (let [usage (fn [input cached output]
                {:input-tokens input :cached-input-tokens cached :output-tokens output})
        previous (usage 2565158 221952 16248)
        latest (usage 69119 8960 469)
        state (m/store state/combine-session {:turns {0 {:external-usage {"1" previous}}
                                                       1 {:status :running}}})
        index> (chat-index/index-signal "external-statistics" nil (flow/flow (m/signal state/combine-session state)))
        tail {:anchor :tail :limit 1}
        conn (wire/connect! (fn [_] (chat-index/observe index> {} tail)))]
    (try
      (wire/receive! conn (wire/subscribe 1 [:any :agent/chat {:window tail}]))
      (wire/complete! conn)
      (state {:last-usage latest :turns {1 {:external-usage {"2" latest}}}})
      (let [session (:session (peek (wire/values conn 1)))]
        (is (= latest (:last-usage session)))
        (is (= {:turns 2 :rounds 2 :input-tokens 2634277 :cached-input-tokens 230912
                :output-tokens 16717 :total-tokens 2650994 :cache-hit (/ 230912.0 2634277)}
               (:statistics session))))
      (finally ((:cancel! conn)) (state)))))

(deftest chat-window-folds-thinking-around-tools-and-keeps-the-answer-addressable
  (let [id "work"
        state (m/store state/combine-session
                       {:turns {1 {:rounds {1 {:thinking "before" :result {:tool-calls [{:id "a" :name "read"}]}}
                                            2 {:thinking "between" :result {:tool-calls [{:id "b" :name "read"}]}}
                                            3 {:thinking "after" :text "Done"}}}}})
        index> (chat-index/index-signal id nil (flow/flow (m/signal state/combine-session state)))
        conn (wire/connect! (fn [[_ _ {:keys [window]}]] (chat-index/observe index> {} window)))
        tail {:anchor :tail :limit 10}
        latest #(peek (wire/values conn 1))]
    (try
      (wire/receive! conn (wire/subscribe 1 [:any :agent/chat {:window tail}]))
      (let [initial (latest)
            [group answer] (get-in initial [:window :top])
            rows (mapv #(get-in % [2 :data]) (:batch initial))]
        (is (= [:tool-group :assistant] (mapv :type rows)))
        (is (= (chat/assistant-id id 1 3) answer))
        (is (= "Done" (:content (second rows))))
        (is (not-any? :thinking rows))
        (is (= {:item-count 5 :tool-count 2} (select-keys (:summary (first rows)) [:item-count :tool-count])))
        (wire/complete! conn)
        (wire/receive! conn {:op :input :slot 1 :input (assoc tail :children {group {:start 0 :limit 5}})})
        (let [members (mapv #(get-in % [2 :data]) (:batch (latest)))]
          (is (= [:thinking :tool :thinking :tool :thinking] (mapv :type members)))
          (is (= ["before" "between" "after"] (keep :thinking members)))))
      (finally ((:cancel! conn)) (state)))))

(deftest chat-slot-delivers-a-tool-group-without-its-member-bodies
  (let [id "tools-fixture"
        assistant (chat/assistant-id id 1 2)
        member (fn [n] (chat/tool-id assistant (str "call-" n)))
        calls (mapv (fn [n] {:id (str "call-" n) :name "read" :args {:path (str "fixture/" n)}}) (range 100))
        state (m/store state/combine-session
                       {:turns {1 {:user-messages [{:text "Inspect"}]
                                   :rounds {2 {:result {:tool-calls calls}}
                                            3 {:text "Done"}}}}})
        index> (chat-index/index-signal id nil (flow/flow (m/signal state/combine-session state)))
        conn (wire/connect! (fn [[_ _ {:keys [window]}]] (chat-index/observe index> {} window)))
        look! (fn [window] (wire/receive! conn {:op :input :slot 1 :input window}))
        latest #(peek (wire/values conn 1))
        tail {:anchor :tail :limit 3}]
    (try
      (wire/receive! conn (wire/subscribe 1 [:any :agent/chat {:window tail}]))
      (let [initial (latest)
            group (get-in initial [:window :top 1])
            towards (assoc tail :children {group {:start 20 :limit 4}})]
        (is (= [:user :tool-group :assistant] (mapv #(get-in % [2 :data :type]) (:batch initial))))
        (is (= 100 (get-in initial [:batch 1 2 :data :summary :item-count])))
        (is (nil? (get-in initial [:batch 1 2 :data :items])))
        (wire/complete! conn)
        (look! towards)
        (is (= (mapv member (range 20 24)) (mapv second (:batch (latest)))))
        (wire/complete! conn)
        (look! (assoc tail :children {}))
        (is (= {} (get-in (latest) [:window :children])))
        (wire/complete! conn)
        (let [closed (latest)]
          (state {:turns {1 {:rounds {2 {:tools {"call-21" {:output "completed offscreen"}}}}}}})
          (is (= closed (latest)) "An offscreen body update need not emit even a summary"))
        (look! towards)
        (is (= [(member 21)] (mapv second (:batch (latest)))))
        (is (= :patch (ffirst (:batch (latest)))))
        (wire/complete! conn)
        (look! {:anchor (member 78) :limit 3})
        (is (= group (get-in (latest) [:window :top 1])))
        (is (some #{(member 78)} (get-in (latest) [:window :children group :keys]))))
      (finally ((:cancel! conn)) (state)))))

(defspec assistant-patches-survive-coalescing-rewrites-and-revisits 500
  (prop/for-all [actions (gen/vector
                         (gen/tuple (gen/elements [:append :replace :clear :status :visit :delete])
                                    (gen/elements ["" "abc" "中文" "🌱" "a much longer stream segment"])
                                    gen/boolean)
                         1 70)]
    (loop [data {:type :assistant :content "first" :thinking "think"}
           published (chat/publish-row nil 1 data)
           baseline nil cached nil revision 2
           remaining actions]
      (if-let [[op text thinking?] (first remaining)]
        (let [field (if thinking? :thinking :content)
              next-data (case op
                          :append (update data field str text)
                          :replace (assoc data field text)
                          :clear (dissoc data field)
                          :status (assoc data :receiving-assistant-output? thinking?)
                          :delete {:type :assistant}
                          data)
              next-row (when-not (= :delete op) (chat/publish-row published revision next-data))
              [kind payload] (when (and (= :visit op) next-row) (chat/diff baseline next-row))
              next-cache (case kind :patch (chat/apply-patch cached payload) :snapshot payload cached)]
          (and (or (not= :visit op) (= next-data (:data next-cache)))
               (recur next-data next-row
                      (if (= :visit op) (chat/baseline next-row) baseline)
                      next-cache (inc revision) (next remaining))))
        true))))

(deftest cross-account-session-reads-need-the-administrator-role
  (with-product
    (fn [{:keys [service sessions] :as fixture}]
      (connect-runner! fixture {:state :ok})
      (let [id (:session_id (await! ((:create-task service) "alice"
                                      {:model_id "m" :runner_id "r" :workdir "/work"})))
            target [:any :agent/session {:session-id id :user-id "alice"}]
            admin {:user_id "root" :role "admin"}
            code (fn [f] (try (f) nil (catch clojure.lang.ExceptionInfo e (:code (ex-data e)))))]
        (testing "a mismatched target is not found and does not load the runtime"
          (is (= :session_not_found
                 (code #((:flow-for service) admin (assoc-in target [2 :user-id] "bob")))))
          (is (nil? ((:loaded-session-for sessions) id))))
        ;; Open as administrator first so the runtime starts under its own account.
        (let [snapshot (take-flow! ((:flow-for service) admin target))]
          (is (= :snapshot (:kind snapshot)))
          (is (= "alice" (get-in snapshot [:metadata :config :user-id])))
          (is (= "r" (get-in snapshot [:metadata :binding :runner-id])))
          (is (= "/work" (get-in snapshot [:metadata :binding :workdir]))))
        ;; The owner path is unchanged and needs no target.
        (is (= :snapshot (:kind (take-flow! ((:flow-for service) {:user_id "alice" :role "user"}
                                             [:any :agent/session {:session-id id}])))))
        ;; Naming another account is an administrator capability only.
        (is (= :admin_required
               (code #((:flow-for service) {:user_id "bob" :role "user"} target))))
        (is (= :admin_required (code #((:flow-for service) "bob" target))))
        ;; Owner resources still resolve for the connection's own identity.
        (doseq [key [[:any :session/index {}]
                     [:any :runner/catalogue {}]
                     [:any :agent/turn-events {}]]]
          (is (some? ((:flow-for service) {:user_id "alice" :role "user"} key))
              (pr-str key)))
        ;; Only a session read accepts a target; other resources stay owner-only.
        (is (= :admin_scope_unsupported
               (code #((:flow-for service) {:user_id "root" :role "admin"}
                                            [:any :session/index {:user-id "alice"}]))))
        (is (= :session_not_found
               (code #((:flow-for service) {:user_id "root" :role "admin"}
                                            [:any :agent/session {:session-id "missing"
                                                                  :user-id "alice"}]))))))))
(deftest thread-labels-carry-only-titles-the-graph-can-show
  (is (= {"t1" "Lesson"}
         (product/thread-labels {"t1" {:id "t1" :title "Lesson"}
                                 "t2" {:id "t2" :title nil}}))
      "an untitled thread contributes nothing, so the graph falls back to its id")
  (is (= {} (product/thread-labels {}))))
(deftest creation-gives-the-thread-an-address
  (with-product
    (fn [{:keys [service] :as fixture}]
      (connect-runner! fixture {:state :ok})
      (let [id (:session_id (await! ((:create-task service) "alice"
                                     {:model_id "m" :runner_id "r" :workdir "/work"
                                      :title "Parser Scan"})))]
        (is (= "parser-scan"
               (:handle (:summary ((:metadata! service) "alice" id))))
            "a created Thread is addressable by a name other Threads can use")))))
