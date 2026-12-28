(ns com.zihao.my-agent-web.rf2.ui.thread-list.model-test
  (:require
   [clojure.test :refer [deftest is]]
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.agent-rf2-chat-surface.wire :as wire]
   [com.zihao.my-agent-web.rf2.ui.agents.model :as agents]
   [com.zihao.my-agent-web.rf2.ui.thread-list.model :as model]
   [com.zihao.my-agent-web.rf2.ui.thread-list.paths :as paths]))

(deftest explicit-default-model-drives-new-thread-selection
  (let [state {:model-options [{:value "minimax"}
                               {:value "kimi"
                                :default? true
                                :reasoning-efforts ["low" "high" "max"]
                                :default-reasoning-effort "max"}]
               :workdirs [{:id "synapse"}]}
        opened (model/open-new-thread-modal state)
        modal (get-in opened paths/new-thread-modal-path)]
    (is (= "kimi" (:model-id modal)))
    (is (= "max" (:reasoning-effort modal)))
    (is (= {"model_id" "kimi"
            "reasoning_effort" "max"
            "workdir_id" "synapse"}
           (model/new-thread-command-input modal)))))

(deftest changing-model-resets-reasoning-effort-to-its-default
  (let [state {:model-options [{:value "kimi"
                                :reasoning-efforts ["low" "high" "max"]
                                :default-reasoning-effort "max"}
                               {:value "minimax"}]
               :ui {:new-thread-modal {:model-id "kimi"
                                       :reasoning-effort "low"}}}
        unsupported (model/set-new-thread-model state "minimax")
        supported (model/set-new-thread-model unsupported "kimi")]
    (is (nil? (get-in unsupported [:ui :new-thread-modal :reasoning-effort])))
    (is (= "max" (get-in supported [:ui :new-thread-modal :reasoning-effort])))
    (is (= supported (model/set-new-thread-reasoning-effort supported "unsupported")))
    (is (= "high"
           (get-in (model/set-new-thread-reasoning-effort supported "high")
                   [:ui :new-thread-modal :reasoning-effort])))))

(deftest optional-default-model-remains-compatible
  (let [state {:model-options [{:value "configured-model"}]}
        opened (model/open-new-thread-modal state)]
    (is (nil? (get-in opened (conj paths/new-thread-modal-path :model-id))))))

(deftest new-thread-preselects-the-active-threads-frozen-model
  ;; The session row freezes the model the thread was created with, so the modal
  ;; can preselect it instead of falling back to the catalogue default.
  (let [state {:rf2/host {:kind :missionary}
               :active-thread-id "thread-1"
               :threads [{:id "thread-1" :model-id "kimi" :workdir-id "/project"}]
               :model-options [{:value "minimax" :default? true} {:value "kimi"}]
               :workdirs [{:id "/project"}]}
        modal (get-in (model/open-new-thread-modal state) paths/new-thread-modal-path)]
    (is (= "kimi" (:model-id modal)))))

(deftest learning-mode-adds-the-workflow-without-overloading-the-model
  (let [modal {:workflow "learn-teach"
               :model-id "kimi"
               :runner-id "runner-1"
               :workdir-id "/project"}]
    (is (= {"workflow_kind" "learn-teach"
            "model_id" "kimi"
            "runner_id" "runner-1"
            "workdir_id" "/project"}
           (model/new-thread-command-input modal)))
    (is (nil? (get (model/new-thread-command-input
                    (assoc modal :workflow "agent"))
                   "workflow_kind")))
    (let [state (assoc-in {:rf2/host {:kind :missionary}} paths/new-thread-modal-path modal)
          request (:request (model/create-thread-command-intent state))]
      (is (= {:url "/api/sessions" :method :post
              :body {:model-id "kimi" :agent-id "learn-teach"
                     :runner-id "runner-1" :workdir "/project"}}
             request))
      (is (= (dissoc (:body request) :agent-id)
             (get-in (model/create-thread-command-intent
                       (model/set-new-thread-workflow state "agent")) [:request :body]))))))

(deftest directory-agent-selection-does-not-replace-thread-binding
  (let [state (-> {:rf2/host {:kind :missionary :capabilities #{:agent-directory}}
                   :server-session {:status :authenticated}}
                  (assoc-in agents/directory-path
                            {:status :success :default-agent-id "normal"
                             :agents [{:id "normal"} {:id "custom-review"}]})
                  (assoc-in paths/new-thread-modal-path
                            {:model-id "kimi" :runner-id "runner-1" :workdir-id "/project"
                             :reasoning-effort "high"}))
        selected (model/set-new-thread-agent state "custom-review")
        removed (assoc-in selected (conj agents/directory-path :agents) [{:id "normal"}])
        rejected (assoc-in selected (conj paths/new-thread-modal-path :rejected-agent-id) "custom-review")]
    (is (= "normal" (get-in (model/create-thread-command-intent state) [:request :body :agent-id])))
    (is (= {:agent-id "custom-review" :model-id "kimi" :effort "high"
            :runner-id "runner-1" :workdir "/project"}
           (get-in (model/create-thread-command-intent selected) [:request :body])))
    (doseq [stale [removed rejected]]
      (is (= {:id "custom-review" :stale? true :valid? false} (model/agent-selection stale)))
      (is (:create-disabled? (model/build-render-model stale))))
    (is (not (:create-disabled? (model/build-render-model (model/set-new-thread-agent rejected "normal")))))))

(deftest identity-definition-and-environment-are-independent
  (let [state (-> {:rf2/host {:kind :missionary :capabilities #{:agent-directory}
                              :runtimes ["builtin" "dsh"]}
                   :server-session {:status :authenticated} :split-server? true
                   :model-options [{:value "tutor-model"}]
                   :space-directory {:bots {"b" {:id "b" :owner :me :settings {:model-id "tutor-model"}}
                                            "foreign" {:id "foreign" :owner "other"}}
                                     :sandboxes [{:machine "studio"}]}}
                  (assoc-in agents/directory-path {:status :success :default-agent-id "normal"
                                                   :agents [{:id "normal"} {:id "learn"}]})
                  (assoc-in paths/new-thread-modal-path {:open? true :model-id "old" :agent-id "learn"
                                                         :runner-id "offline" :workdir-id "/project"}))
        native (model/set-new-thread-bot state "b")
        sandbox (model/set-new-thread-environment native "sandbox" "studio")
        override (model/set-new-thread-agent sandbox "learn")
        body #(wire/encode-value (get-in (model/create-thread-command-intent %) [:request :body]))
        disabled? #(:create-disabled? (model/build-render-model %))]
    (is (= state (model/set-new-thread-bot state "foreign")))
    (is (disabled? native))
    (is (= {"bot_id" "b" "model_id" "tutor-model" "runner_id" "offline" "workdir" "/project"} (body native)))
    (is (= (body native) (body (model/set-new-thread-environment sandbox "native" nil))))
    (is (= (assoc (body sandbox) "agent_id" "learn") (body override)))
    (is (= (body sandbox) (body (model/set-new-thread-agent override ""))))
    (is (= {"agent_id" "normal" "machine" "studio" "model_id" "tutor-model"}
           (body (model/set-new-thread-bot override ""))))
    (is (disabled? (assoc-in sandbox [:space-directory :bots] {})))
    (is (not (disabled? sandbox)))
    (is (= {"bot_id" "b" "machine" "studio" "model_id" "tutor-model"} (body sandbox)))
    (is (disabled? (assoc-in sandbox [:space-directory :sandboxes] [])))))

(deftest external-runtime-selector-converges-agent-bot-and-environment
  (let [base {:rf2/host {:kind :missionary :capabilities #{:agent-directory}
                         :runtimes ["builtin" "dsh"]}
              :server-session {:status :authenticated}
              :split-server? true
              :runners [{:id "r" :online? true :directories ["/work"]}]
              :space-directory {:bots {"b" {:id "b" :owner :me}}
                                :sandboxes [{:machine "studio"}]}}
        single-runtime-rm (model/build-render-model (assoc-in base [:rf2/host :runtimes] ["builtin"]))
        state (-> base
                  (assoc-in agents/directory-path
                            {:status :success :default-agent-id "normal"
                             :agents [{:id "normal"} {:id "learn-teach"} {:id "custom-1"}]})
                  (assoc-in paths/new-thread-modal-path
                            {:open? true :bot-id "b" :environment "server"
                             :agent-id "learn-teach" :model-id "kimi" :reasoning-effort "high"
                             :runner-id "r" :workdir-id "/work"}))
        dsh (model/set-new-thread-runtime state "dsh")
        dsh-with-preset (-> dsh
                            (assoc-in [:ui :agent-presets]
                                      {:binding {:runtime "dsh" :runner-id "r" :workdir "/work"}
                                       :presets [{:id "standard" :name "Standard"}]})
                            (assoc-in (conj paths/new-thread-modal-path :preset-id) "standard"))
        request-body #(get-in (model/create-thread-command-intent %) [:request :body])
        dsh-rm (model/build-render-model dsh-with-preset)
        no-model (-> dsh-with-preset
                     (assoc :models-error "Unavailable")
                     (model/set-new-thread-model nil))]
    (is (nil? (:runtime-picker single-runtime-rm)))
    (is (= {:value "dsh" :runtimes ["builtin" "dsh"]} (:runtime-picker dsh-rm)))
    (is (true? (:runtime-owns-model? dsh-rm)))
    (is (true? (:agent-locked? dsh-rm)))
    (is (true? (:bot-disabled? dsh-rm)))
    (is (true? (:non-native-disabled? dsh-rm)))
    (is (= ["normal"] (mapv :id (get-in dsh-rm [:agent-picker :agents]))))
    (is (= "normal" (get-in dsh (conj paths/new-thread-modal-path :agent-id))))
    (is (nil? (get-in dsh (conj paths/new-thread-modal-path :bot-id))))
    (is (= "native" (get-in dsh (conj paths/new-thread-modal-path :environment))))
    ;; Incompatible mutations are ignored while DSH is selected.
    (is (= dsh (model/set-new-thread-agent dsh "learn-teach")))
    (is (= dsh (model/set-new-thread-bot dsh "b")))
    (is (= dsh (model/set-new-thread-environment dsh "server" nil)))
    (is (= {:runtime "dsh" :runner-id "r" :workdir "/work"} (model/preset-binding dsh)))
    (is (false? (:create-disabled? (model/build-render-model no-model))))
    (is (true? (:create-disabled? (model/build-render-model (assoc no-model :runners [])))))
    (is (= {:runtime "dsh" :agent-id "normal" :preset-id "standard" :runner-id "r" :workdir "/work"}
           (request-body dsh-with-preset)))
    ;; Switching back to builtin restores model request shape without leaking preset or runtime.
    (let [back (model/set-new-thread-runtime dsh-with-preset "builtin")]
      (is (= {:agent-id "normal" :model-id "kimi" :effort "high" :runner-id "r" :workdir "/work"}
             (request-body back)))
      (is (nil? (model/preset-binding back))))))

(deftest new-thread-agy-runtime-selects-model-and-thought-level
  (let [base {:split-server? true
              :server-session {:status :authenticated}
              :rf2/host {:kind :missionary :capabilities #{:agent-directory}
                         :runtimes ["builtin" "dsh" "agy"]}
              :runners [{:id "r" :online? true :directories ["/work"]}]
              :model-options [{:value "kimi" :label "Kimi" :reasoning-efforts ["high"]}]
              :space-directory {:bots {"b" {:id "b" :owner :me}}
                                :sandboxes [{:machine "studio"}]}}
        state (-> base
                  (assoc-in agents/directory-path
                            {:status :success :default-agent-id "normal"
                             :agents [{:id "normal"} {:id "learn-teach"}]})
                  (assoc-in paths/new-thread-modal-path
                            {:open? true :bot-id "b" :environment "server"
                             :agent-id "learn-teach" :model-id "kimi" :reasoning-effort "high"
                             :runner-id "r" :workdir-id "/work"}))
        agy (model/set-new-thread-runtime state "agy")
        models [{:id "gemini-4-neon" :name "Gemini Neon" :is-default true
                 :thought-levels ["low" "medium" "high" "xhigh"] :default-thought-level "high"}
                {:id "claude-opus-5-5" :name "Claude Opus 5.5"
                 :thought-levels ["low" "medium" "high"] :default-thought-level "medium"}]
        agy-loading-rm (model/build-render-model agy)
        agy-ready (-> agy
                      (assoc-in [:ui :agent-presets]
                                {:binding {:runtime "agy" :runner-id "r" :workdir "/work"}
                                 :models models})
                      (model/set-new-thread-runtime-model "gemini-4-neon"))
        agy-switched (-> agy-ready
                         (model/set-new-thread-runtime-model "claude-opus-5-5")
                         (model/set-new-thread-runtime-thought-level "low"))
        request-body #(get-in (model/create-thread-command-intent %) [:request :body])]
    (is (true? (:create-disabled? agy-loading-rm)))
    (is (true? (:runtime-owns-model? agy-loading-rm)))
    (is (true? (:agent-locked? agy-loading-rm)))
    (is (= {:runtime "agy" :runner-id "r" :workdir "/work"} (model/preset-binding agy)))
    (is (false? (:create-disabled? (model/build-render-model agy-ready))))
    (is (= {:runtime "agy" :agent-id "normal" :model-id "gemini-4-neon" :effort "high"
            :runner-id "r" :workdir "/work"}
           (request-body agy-ready)))
    (is (= {:runtime "agy" :agent-id "normal" :model-id "claude-opus-5-5" :effort "low"
            :runner-id "r" :workdir "/work"}
           (request-body agy-switched)))))

(deftest settings-link-follows-host-capability
  (is (false? (:settings-available? (model/build-render-model {}))))
  (doseq [capability [:account-preferences
                      :agent-skills-config
                      :codex-device-auth]]
    (is (:settings-available?
         (model/build-render-model
          (assoc-in {} chat-surface/host-path
                    {:capabilities #{capability}}))))))

(deftest knowledge-graph-link-follows-host-capability
  (is (false? (:knowledge-graph-available?
               (model/build-render-model
                (assoc-in {} chat-surface/host-path {:capabilities #{}}))))
      "a Server without the read model must not offer the page")
  (is (:knowledge-graph-available?
       (model/build-render-model
        (assoc-in {} chat-surface/host-path {:capabilities #{:knowledge-graph}}))))
  (is (false? (:knowledge-graph-available?
               (model/build-render-model
                (assoc-in {} chat-surface/host-path
                          {:capabilities #{:knowledge-extraction}}))))
      "extraction does not imply a graph page"))

(deftest admin-link-follows-server-role
  (is (false? (:admin-available? (model/build-render-model {}))))
  (is (not (:admin-available?
            (model/build-render-model {:server-session {:role "user"}}))))
  ;; One privileged role: `admin` is the only tier, so it opens the console.
  (is (:admin-available?
       (model/build-render-model {:server-session {:role "admin"}}))))

(deftest new-thread-model-options-prepend-default-fallback
  (let [options (model/new-thread-model-options
                 [{:value "kimi" :label "Kimi"}
                  {:value "gpt-5.5" :label "GPT-5.5"}]
                 "Default model")]
    (is (= ["" "kimi" "gpt-5.5"] (mapv :value options)))
    (is (= "Default model" (:label (first options))))
    (is (:default-fallback? (first options)))))

(deftest new-thread-model-options-keep-explicit-default
  (let [model-options [{:value "kimi" :label "Kimi" :default? true}
                       {:value "gpt-5.5" :label "GPT-5.5"}]]
    (is (= model-options
           (model/new-thread-model-options model-options "Default model")))))

(deftest split-thread-binding-only-selects-online-runners
  (let [state {:split-server? true
               :runners [{:id "b" :online? false :directories ["/shared" "/only-b"]}
                         {:id "a" :online? true :directories ["/shared" "/only-a"]}
                         {:id "empty" :online? true :directories []}]
               :model-options [{:value "kimi" :default? true}]}
        opened (model/open-new-thread-modal state)
        rejected (model/set-new-thread-runner opened "b")
        render-model (model/build-render-model rejected)]
    (is (= "a" (get-in opened (conj paths/new-thread-modal-path :runner-id))))
    (is (= opened rejected))
    (is (= ["/shared" "/only-a"] (mapv :id (:workdirs render-model))))
    (is (false? (:create-disabled? render-model)))
    (is (= {"runner_id" "a" "workdir_id" "/shared" "model_id" "kimi"}
           (:input (model/create-thread-command-intent rejected))))
    (is (:create-disabled?
         (model/build-render-model (model/set-new-thread-workdir rejected "/only-b"))))
    (is (:create-disabled?
         (model/build-render-model (model/set-new-thread-runner rejected "empty"))))
    (is (:create-disabled?
         (model/build-render-model
          (assoc-in rejected [:ui :command-status model/create-thread-action :state] :pending))))
    (is (:create-disabled?
         (model/build-render-model
          (model/open-new-thread-modal
           (assoc state :runners [(first (:runners state))])))))))

(deftest contextual-create-prefills-folder-and-current-native-runner
  (let [state {:split-server? true
               :rf2/native-host {:runner-id "native"}
               :active-thread-id "active"
               :threads [{:id "active" :runner-id "other" :workdir-id "/other"}]
               :runners [{:id "other" :online? true :directories ["/shared" "/other"]}
                         {:id "native" :online? true :directories ["/shared" "/native"]}]
               :model-options [{:value "kimi" :default? true}]
               :ui {:new-thread-modal {:runner-id "other"
                                       :workdir-id "/other"
                                       :model-id "kimi"}}}
        native-modal (get-in (model/open-new-thread-modal state)
                             paths/new-thread-modal-path)
        shared-modal (get-in (model/open-new-thread-modal state {:workdir-id "/shared"})
                             paths/new-thread-modal-path)
        other-modal (get-in (model/open-new-thread-modal state {:workdir-id "/other"})
                            paths/new-thread-modal-path)]
    (is (= ["native" "/shared" "kimi"]
           (mapv native-modal [:runner-id :workdir-id :model-id])))
    (is (= ["native" "/shared" "kimi"]
           (mapv shared-modal [:runner-id :workdir-id :model-id])))
    (is (= ["other" "/other" "kimi"]
           (mapv other-modal [:runner-id :workdir-id :model-id])))))

(deftest local-folder-picker-availability-follows-environment-runner-and-native-host
  (let [base {:split-server? true
              :rf2/native-host {:available? true :runner-id "local"}
              :runners [{:id "local" :online? true :directories ["/a"]}
                        {:id "remote" :online? true :directories []}]
              :model-options [{:value "kimi" :default? true}]}
        opened (model/open-new-thread-modal base)
        on-remote (model/set-new-thread-runner opened "remote")
        on-sandbox (model/set-new-thread-environment opened "sandbox" "studio-box")
        on-server (model/set-new-thread-environment opened "server" nil)
        in-browser (model/open-new-thread-modal (dissoc base :rf2/native-host))
        local-offline (model/open-new-thread-modal
                       (assoc base :runners [{:id "local" :online? false :directories []}]))
        browser-offline (model/open-new-thread-modal
                         (-> base
                             (dissoc :rf2/native-host)
                             (assoc :runners [{:id "remote" :online? false :directories []}])))]
    (is (= {:available? true :offline? false :has-selected-runner? true
            :runner-id "local" :status nil :path nil :disabled? false}
           (:local-folder-picker (model/build-render-model opened))))
    (is (= {:available? false :offline? false :has-selected-runner? true
            :status nil :disabled? true}
           (:local-folder-picker (model/build-render-model on-remote))))
    (is (nil? (:local-folder-picker (model/build-render-model on-sandbox))))
    (is (nil? (:local-folder-picker (model/build-render-model on-server))))
    (is (= {:available? false :offline? false :has-selected-runner? true
            :status nil :disabled? true}
           (:local-folder-picker (model/build-render-model in-browser))))
    (is (= {:available? true :offline? true :has-selected-runner? false
            :runner-id "local" :status nil :disabled? true}
           (:local-folder-picker (model/build-render-model local-offline))))
    (is (= {:available? false :offline? true :has-selected-runner? false
            :status nil :disabled? true}
           (:local-folder-picker (model/build-render-model browser-offline))))))

(deftest local-folder-add-detects-diff-syncs-from-catalogue-and-handles-timeout
  (is (= "/work/new"
         (model/detect-added-directory ["/work/a/"] ["/work/a" "/work/new/"])))
  (is (nil? (model/detect-added-directory ["/work/a"] ["/work/a/"])))
  (is (= ["/work/a"]
         (model/native-directory-paths
          {:rf2/native-host {:directories [{:id "/work/a" :path "/work/a/"}]}})))
  (let [state (-> {:split-server? true
                   :rf2/native-host {:available? true :runner-id "local"
                                     :directories [{:id "/work/a" :path "/work/a"}]}
                   :runners [{:id "local" :online? true :directories ["/work/a"]}
                             {:id "remote" :online? true :directories ["/remote/x"]}]
                   :model-options [{:value "kimi" :default? true}]}
                  model/open-new-thread-modal)
        picking (model/begin-add-local-folder state)
        cancelled (model/finish-add-local-folder-cancelled picking "local")
        syncing (model/resolve-added-local-folder picking "local" "/work/new/" :tok-1)
        timed-out (model/timeout-sync-local-folder syncing :tok-1)
        synced-from-syncing (-> syncing
                                (assoc-in [:runners 0 :directories] ["/work/a" "/work/new"])
                                model/sync-local-folder-from-catalogue)
        synced-after-timeout (-> timed-out
                                 (assoc-in [:runners 0 :directories] ["/work/a" "/work/new"])
                                 model/sync-local-folder-from-catalogue)
        instant-synced (-> picking
                           (assoc-in [:runners 0 :directories] ["/work/a" "/work/new"])
                           (model/resolve-added-local-folder "local" "/work/new" :tok-2))]
    ;; Picking & syncing disable Create to prevent 409 before catalogue catches up.
    (is (= :picking (get-in picking (conj paths/new-thread-modal-path :folder-add :status))))
    (is (:create-disabled? (model/build-render-model picking)))
    (is (nil? (get-in cancelled (conj paths/new-thread-modal-path :folder-add))))
    (is (false? (:create-disabled? (model/build-render-model cancelled))))
    (is (= {:status :syncing :runner-id "local" :path "/work/new" :token :tok-1}
           (get-in syncing (conj paths/new-thread-modal-path :folder-add))))
    (is (:create-disabled? (model/build-render-model syncing)))
    ;; Timeout transitions state without losing pending path; late arrival still selects it.
    (is (= {:status :timeout :runner-id "local" :path "/work/new"}
           (get-in timed-out (conj paths/new-thread-modal-path :folder-add))))
    (is (= "/work/new" (get-in synced-from-syncing (conj paths/new-thread-modal-path :workdir-id))))
    (is (nil? (get-in synced-from-syncing (conj paths/new-thread-modal-path :folder-add))))
    (is (false? (:create-disabled? (model/build-render-model synced-from-syncing))))
    (is (= "/work/new" (get-in synced-after-timeout (conj paths/new-thread-modal-path :workdir-id))))
    (is (nil? (get-in synced-after-timeout (conj paths/new-thread-modal-path :folder-add))))
    ;; If Runner already reported the directory before promise settled, select immediately.
    (is (= "/work/new" (get-in instant-synced (conj paths/new-thread-modal-path :workdir-id))))
    (is (nil? (get-in instant-synced (conj paths/new-thread-modal-path :folder-add))))))

(deftest local-folder-sync-discards-stale-state-on-runner-switch-close-or-sandbox
  (let [state (-> {:split-server? true
                   :rf2/native-host {:available? true :runner-id "local"}
                   :runners [{:id "local" :online? true :directories []}
                             {:id "remote" :online? true :directories ["/remote/x"]}]
                   :model-options [{:value "kimi" :default? true}]}
                  model/open-new-thread-modal
                  model/begin-add-local-folder
                  (model/resolve-added-local-folder "local" "/work/new" :tok-1))
        switched (model/set-new-thread-runner state "remote")
        closed (model/close-new-thread-modal state)
        sandboxed (model/set-new-thread-environment state "sandbox" "studio-box")]
    (is (nil? (get-in switched (conj paths/new-thread-modal-path :folder-add))))
    (is (= "/remote/x" (get-in switched (conj paths/new-thread-modal-path :workdir-id))))
    (is (nil? (get-in closed (conj paths/new-thread-modal-path :folder-add))))
    (is (nil? (get-in sandboxed (conj paths/new-thread-modal-path :folder-add))))
    ;; Late timeout token from old sync must be ignored.
    (is (= switched (model/timeout-sync-local-folder switched :tok-1)))
    ;; Late catalogue update after runner switch must not overwrite remote workdir.
    (let [arrived (-> switched
                      (assoc-in [:runners 0 :directories] ["/work/new"])
                      model/sync-local-folder-from-catalogue)]
      (is (= "/remote/x" (get-in arrived (conj paths/new-thread-modal-path :workdir-id)))))))
