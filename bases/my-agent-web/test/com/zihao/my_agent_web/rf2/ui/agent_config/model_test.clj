(ns com.zihao.my-agent-web.rf2.ui.agent-config.model-test
  (:require
   [clojure.test :refer [deftest is testing]]
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.my-agent-web.rf2.ui.agent-config.model :as model]))

(def skills-payload
  {:agent-type "kimi"
   :workdir-id "synapse"
   :workdir-path "/tmp/synapse"
   :skills [{:name "one"
             :display-name "One"
             :description "First workflow."
             :short-description "First workflow."
             :path "/tmp/synapse/.agents/skills/one/SKILL.md"
             :scope "repo"
             :included true
             :allow-implicit-invocation true
             :source "repo-agents-skills"}
            {:name "two"
             :display-name "Two"
             :description "Second workflow."
             :short-description "Second workflow."
             :path "/tmp/synapse/.agents/skills/two/SKILL.md"
             :scope "user"
             :included false
             :allow-implicit-invocation true
             :source "user-home-agents-skills"}]})

(defn- state-with-skills
  ([] (state-with-skills nil))
  ([ui]
   (-> {}
       (assoc-in chat-surface/host-path
                 {:capabilities #{:agent-skills-config}})
       (assoc :agent-options [{:value "kimi" :label "Kimi" :default? true}
                              {:value "minimax" :label "MiniMax"}])
       (assoc :workdirs [{:id "synapse" :name "Synapse"}])
       (assoc :ui {:agent-config ui}))))

(deftest resource-query-uses-requested-selection
  (is (= {:resource model/skills-resource
          :params {:agent-id "kimi" :workdir-id "synapse"}}
         (model/resource-query nil nil "synapse")))
  (is (= {:resource model/skills-resource
          :params {:agent-id "minimax"
                   :runner-id "runner-1"
                   :workdir-id "synapse"}}
         (model/resource-query :minimax "runner-1" "synapse"))))

(deftest selection-requires-and-scopes-a-workdir
  (testing "no configured workdir is a normal empty prerequisite state"
    (let [db (assoc-in {} chat-surface/host-path
                       {:capabilities #{:agent-skills-config}})]
      (is (= :needs-workdir (:state (model/render-model db nil))))
      (is (nil? (model/current-resource-query db)))))
  (testing "split-server selection keeps Runner ownership"
    (let [db {:split-server? true
              :runners [{:id "runner-b" :online? false
                         :directories ["/repo-b"]}
                        {:id "runner-a" :display-name "Mac mini" :online? true
                         :directories ["/repo-a"]}]}
          query (model/current-resource-query db)]
      (is (= "runner-a" (model/selected-runner-id db)))
      (is (= "Mac mini" (:display-name (second (model/runner-options db)))))
      (is (= "/repo-a" (model/selected-workdir-id db "runner-a")))
      (is (= {:agent-id "kimi"
              :runner-id "runner-a"
              :workdir-id "/repo-a"}
             (:params query))))))

(deftest render-model-normalizes-skills-and-counts
  (let [render-model (model/render-model (state-with-skills)
                                         {:status :loaded :data skills-payload})]
    (is (= :ready (:state render-model)))
    (is (:capability? render-model))
    (is (= "kimi" (:agent-id render-model)))
    (is (= "synapse" (:workdir-id render-model)))
    (is (= 2 (:total-count render-model)))
    (is (= 1 (:included-count render-model)))
    (is (= ["one" "two"] (mapv :name (:skills render-model))))
    (is (= [true false] (mapv :included? (:skills render-model))))
    (is (= ["repo" "user"] (mapv :scope (:skills render-model))))
    (is (false? (:empty? render-model)))))

(deftest render-model-tracks-pending-and-command-errors
  (let [render-model (model/render-model
                      (state-with-skills
                       {:pending-paths #{"/tmp/synapse/.agents/skills/one/SKILL.md"}
                        :command-error {:code "unknown_skill"
                                        :message "Unknown skill path"}})
                      {:status :loaded :data skills-payload})]
    (is (= #{"/tmp/synapse/.agents/skills/one/SKILL.md"}
           (:pending-paths render-model)))
    (is (= "unknown_skill" (get-in render-model [:command-error :code])))))

(deftest render-model-loading-error-and-unavailable-states
  (testing "initial load"
    (let [db (-> {}
                 (assoc-in chat-surface/host-path
                           {:capabilities #{:agent-skills-config}})
                 (assoc :workdirs [{:id "synapse"}]))]
      (is (= :loading (:state (model/render-model db nil))))))
  (testing "backend advertises the capability but the load failed"
    (let [db (-> {}
                 (assoc-in chat-surface/host-path
                           {:capabilities #{:agent-skills-config}})
                 (assoc :workdirs [{:id "synapse"}]))
          render-model (model/render-model db {:status :error
                                               :error {:code "boom"
                                                       :message "Boom"}})]
      (is (= :error (:state render-model)))
      (is (= "boom" (get-in render-model [:load-error :code])))))
  (testing "Clojure host has no capability"
    (is (= :unavailable (:state (model/render-model {} nil)))))
  (testing "a failed refresh keeps the previous list visible"
    (let [db (state-with-skills)
          render-model (model/render-model
                        db
                        {:status :loaded
                         :data skills-payload
                         :refresh-error {:code "boom" :message "Boom"}})]
      (is (= :ready (:state render-model)))
      (is (= 2 (:total-count render-model)))
      (is (= "boom" (get-in render-model [:load-error :code]))))))

(deftest render-model-uses-resolved-workdir-from-response
  (let [render-model (model/render-model
                      (state-with-skills)
                      {:status :loaded
                       :data (assoc skills-payload
                                    :workdir-id "resolved-workdir")})]
    (is (= "resolved-workdir" (:workdir-id render-model)))))
