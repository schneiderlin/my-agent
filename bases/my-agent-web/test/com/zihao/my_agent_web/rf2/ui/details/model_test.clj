(ns com.zihao.my-agent-web.rf2.ui.details.model-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.session.model :as session]
   [com.zihao.my-agent-web.rf2.ui.details.model :as model]
   [com.zihao.my-agent-web.rf2.ui.details.paths :as paths]))

(def session-id "t-1")

(def session-state
  {:status :idle
   :last-usage {:input-tokens 118400
                :output-tokens 900}
   :metadata
   {:agent-id "agent-a"
    :binding {:runner-id "runner-1"
              :workdir "/work/repo"}
    :config {:model-id "model-a"
             :remote-model "Model A"
             :effort :max
             :context-window 200000
             :max-output-tokens 32000
             :agent-definition
             {:id "agent-definition-a" :name "Frozen Agent"
              :prompt "System prompt."
              :tools [{:name "read"
                       :description "Read files."
                       :input-schema {:type "object"}}]}
             :creation-context
             {:agents-md {:path "AGENTS.md"
                          :content "Agent rules."}
              :shell-instructions "Shell rules."
              :skills [{:name "skill-a"
                        :description "Skill A."
                        :path ".agents/skills/skill-a/SKILL.md"
                        :scope "repo"
                        :source "workspace"}]}}}})

(def index-row
  {:id session-id
   :title "Thread one"
   :status :running
   :agent-id "row-agent"
   :runner-id "row-runner"
   :workdir "/row/workdir"})

(defn- db
  ([]
   (db session-state))
  ([session-data]
   {:active-thread-id session-id
    :resources {session/index-key
                {:status :success
                 :data {:sessions {session-id index-row}}}
                (session/session-key session-id)
                {:status :success
                 :data session-data}}}))

(deftest switching-model-only-affects-the-selected-server-owned-thread
  (let [state (-> (db)
                  (assoc :rf2/host {:kind :missionary}
                         :models [{:id "b" :effort-options ["low" "high"] :default-effort "high"}
                                  {:id "c"}])
                  (assoc-in paths/editor-path {:thread-id session-id}))
        choose #(update-in state paths/editor-path merge %)]
    (testing "deleted model needs explicit replacement, not an implicit first option"
      (is (:open? (model/model-editor state)))
      (is (nil? (model/model-request state)))
      (is (= {:url "/api/sessions/t-1/model" :method :post
              :body {:model-id "b" :reasoning-effort "high"}}
             (model/model-request (choose {:model-id "b"}))))
      (is (= {:model-id "c" :reasoning-effort nil}
             (:body (model/model-request (choose {:model-id "c" :effort "high"}))))))
    (testing "effort alone can change"
      (is (= {:model-id "model-a" :reasoning-effort "low"}
             (:body (model/model-request (update (choose {:effort "low"}) :models conj
                                                 {:id "model-a" :effort-options ["low" "max"]}))))))
    (is (nil? (model/model-request (choose {:thread-id "another" :model-id "b"}))))
    (is (nil? (model/model-request (choose {:pending? true :model-id "b"}))))
    (is (nil? (model/model-editor (update-in state [:resources (session/session-key session-id)
                                                    :data :metadata :config] dissoc :model-id))))
    (testing "external runtime hides model editor and exposes runtime metadata"
      (let [dsh-state (-> state
                          (assoc-in [:resources (session/session-key session-id) :data :metadata :config :runtime]
                                    {:kind :dsh :preset-id "standard"}))
            headless-state (-> state
                               (assoc-in [:resources (session/session-key session-id) :data :metadata :config :runtime]
                                         {:kind :dsh}))]
        (is (nil? (model/model-editor dsh-state)))
        (is (= {:kind :dsh :preset-id "standard"} (:runtime (model/build-render-model dsh-state))))
        (is (nil? (model/model-editor headless-state)))
        (is (= {:kind :dsh} (:runtime (model/build-render-model headless-state))))))))

(deftest the-index-row-label-wins-over-the-live-config
  (let [row (assoc index-row :model-id "model-row" :model-label "Kimi")
        render-model (model/build-render-model
                      {:active-thread-id session-id
                       :resources {session/index-key
                                   {:status :success
                                    :data {:sessions {session-id row}}}
                                   (session/session-key session-id)
                                   {:status :success
                                    :data session-state}}})]
    (is (= {:id "model-row"
            :label "Kimi"
            :effort :max
            :max-output-tokens 32000}
           (:model render-model)))))

(deftest session-metadata-projects-the-canonical-render-model
  (let [render-model (model/build-render-model (db))]
    (testing "identity and live session state"
      (is (:detail-loaded? render-model))
      (is (= session-id (:active-thread-id render-model)))
      (is (= {:id session-id :title "Thread one" :status :idle}
             (:session render-model))))
    (testing "the creation-time agent binding is read-only metadata"
      (is (= {:id "agent-a" :name "Frozen Agent"} (:agent render-model)))
      (is (= {:kind :builtin} (:runtime render-model)))
      (is (= {:runner-id "runner-1" :workdir "/work/repo"}
             (:binding render-model))))
    (testing "the frozen model configuration"
      (is (= {:id "model-a"
              :label "Model A"
              :effort :max
              :max-output-tokens 32000}
             (:model render-model))))
    (testing "creation-context content is display-ready"
      (is (= [{:name "read" :description "Read files."}]
             (:tools render-model)))
      (is (= [{:name "skill-a"
               :description "Skill A."
               :path ".agents/skills/skill-a/SKILL.md"
               :scope "repo"
               :source "workspace"}]
             (:skills render-model)))
      (is (= {:system {:content "System prompt."}
              :agents-md {:path "AGENTS.md" :content "Agent rules."}
              :shell-instructions {:content "Shell rules."}}
             (:prompt render-model)))
      (is (= #{:toolset :skills :system-prompt :agents-md :shell-instructions}
             (:visible-section-ids render-model))))))

(deftest context-usage-comes-from-the-last-recorded-round
  (let [context (:context (model/build-render-model (db)))]
    (is (= 118400 (:used context)))
    (is (= 200000 (:limit context)))
    (is (= "118.4k" (:used-label context)))
    (is (= "200.0k" (:limit-label context)))
    (is (< 59.1 (:percent context) 59.3))
    (is (< 59.1 (:fill-percent context) 59.3))))

(deftest context-usage-is-optional
  (let [render-model (model/build-render-model
                      (db (dissoc session-state :last-usage)))
        context (:context render-model)]
    (is (nil? (:used context)))
    (is (= "200.0k" (:limit-label context)))
    (is (nil? (:percent context)))
    (is (nil? (:fill-percent context)))))

(deftest token-formatting-uses-integer-rounding
  (is (= "118.4k" (model/format-tokens 118400)))
  (is (= "200.0k" (model/format-tokens 200000)))
  (is (= "0.1k" (model/format-tokens 50)))
  (is (= "99.9k" (model/format-tokens 99949)))
  (is (= "100.0k" (model/format-tokens 99950)))
  (is (nil? (model/format-tokens nil)))
  (is (nil? (model/format-tokens -1))))

(deftest index-row-fills-legacy-session-metadata-gaps
  (let [render-model (model/build-render-model
                      (db {:status :failed}))
        context (:context render-model)]
    (is (= "row-agent" (get-in render-model [:agent :id])))
    (is (= "row-runner" (get-in render-model [:binding :runner-id])))
    (is (= "/row/workdir" (get-in render-model [:binding :workdir])))
    (is (= :failed (get-in render-model [:session :status])))
    (is (nil? (get-in render-model [:model :label])))
    (is (nil? (:used context)))
    (is (nil? (:limit context)))))

(deftest missing-session-reserves-the-panel-for-loading
  (let [state {:active-thread-id session-id
               :resources {session/index-key
                           {:status :success
                            :data {:sessions {session-id index-row}}}}}
        render-model (model/build-render-model state)]
    (is (false? (:detail-loaded? render-model)))
    (is (= :loading (get-in render-model [:resource :display-state])))
    (is (nil? (get-in render-model [:model :label])))))

(deftest resource-presentation-preserves-content-while-reconnecting
  (testing "an initial load is loading"
    (is (= :loading (:display-state (model/resource-presentation nil)))))
  (testing "a first-load failure replaces the panel"
    (let [error {:message "offline"}
          presentation (model/resource-presentation
                        {:status :error :error error :data nil})]
      (is (= :error (:display-state presentation)))
      (is (= error (:error presentation)))))
  (testing "a failure after a snapshot keeps the content visible"
    (let [presentation (model/resource-presentation
                        {:status :error
                         :error {:message "timeout"}
                         :data {:status :idle}})]
      (is (= :ready (:display-state presentation)))
      (is (:reconnecting? presentation))
      (is (nil? (:error presentation)))))
  (testing "a successful resource is ready"
    (let [presentation (model/resource-presentation
                        {:status :success :data {:status :idle}})]
      (is (= :ready (:display-state presentation)))
      (is (not (:reconnecting? presentation))))))

(deftest sections-toggle-in-the-module-state
  (testing "toggling adds and removes a visible section"
    (let [expanded (model/toggle-section {} :toolset)
          collapsed (model/toggle-section expanded :toolset)]
      (is (= #{:toolset} (model/expanded-sections expanded)))
      (is (= #{} (model/expanded-sections collapsed)))))
  (testing "string section ids normalize to keywords"
    (is (= #{:skills}
           (model/expanded-sections (model/toggle-section {} "skills")))))
  (testing "unknown or nil section ids are ignored"
    (is (= {} (model/toggle-section {} :unknown)))
    (is (= {} (model/toggle-section {} nil))))
  (testing "existing expansion state is preserved"
    (let [state (assoc-in {} paths/expanded-sections-path #{:skills})]
      (is (= #{:skills :toolset}
             (model/expanded-sections
              (model/toggle-section state :toolset)))))))

(deftest agy-runtime-exposes-model-and-thought-level-without-builtin-editor
  (let [state (assoc-in (db) [:resources (session/read-key (db) session-id) :data :metadata :config :runtime]
                        {:kind :agy :model "gemini-4-neon" :thought-level "high"})
        render-model (model/build-render-model state)]
    (is (= {:kind :agy :model "gemini-4-neon" :thought-level "high"} (:runtime render-model)))
    (is (nil? (:model-editor render-model)))))
