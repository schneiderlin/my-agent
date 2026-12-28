(ns com.zihao.my-agent-web.rf2.ui.agents.scenes
  (:require [com.zihao.my-agent-web.rf2.i18n :as i18n]
            [com.zihao.my-agent-web.rf2.ui.agents.event :as event]
            [com.zihao.my-agent-web.rf2.ui.agents.model :as model]
            [com.zihao.my-agent-web.rf2.ui.agents.view :as view]
            [com.zihao.my-agent-web.rf2.ui.design-system :as ds]
            [com.zihao.re-frame-playbook.interface :as pb]
            [re-frame.core :as rf]
            [reagent.core :as r]))

(def directory-fixture
  {:status :success
   :default-agent-id "normal"
   :agents [{:id "normal" :name "Normal" :builtin true
             :prompt "Help the user understand and change the code in their workspace."
             :tool-ids ["read" "grep" "edit"]}
            {:id "learn-teach" :name "Learn & Teach" :builtin true
             :prompt "Build understanding through concrete examples and questions."
             :tool-ids ["read" "ask_user_question"]}
            {:id "agent-review" :name "Release Notes Reviewer" :builtin false
             :prompt "Check release notes against the changes and flag confusing or missing entries."
             :tool-ids ["read" "grep"]}]
   :tools [{:id "read" :description "Read a workspace file."}
           {:id "grep" :description "Find matching text in the workspace."}
           {:id "edit" :description "Replace a specific span of text in a file."}]})

(defn- preview-event [{:keys [directory editor] :as state} [intent arg id]]
  (condp = intent
    event/edit-id (let [agent (model/find-agent directory id)]
                    (assoc state :editor
                           {:draft (case arg
                                     :new {:mode :new}
                                     :copy (model/copy-draft agent (:tools directory))
                                     (:edit :inspect) (assoc agent :mode arg)
                                     nil)}))
    event/delete-id (if (= arg (:confirm-delete editor))
                      (-> state
                          (update-in [:directory :agents] #(filterv (fn [agent] (not= arg (:id agent))) %))
                          (assoc :editor {:notice :agents/deleted}))
                      (assoc state :editor {:confirm-delete arg}))
    event/cancel-delete-id (assoc state :editor nil)
    event/load-id (assoc state :directory directory-fixture)
    event/save-id (let [{:keys [body error]} (model/validate (:tools directory) arg)
                        id (get-in editor [:draft :id])]
                    (if error
                      (assoc-in state [:editor :error] error)
                      (-> state
                          (update-in [:directory :agents]
                                     (fn [agents]
                                       (if id
                                         (mapv #(if (= id (:id %)) (merge % body) %) agents)
                                         (conj agents (assoc body :id (str (random-uuid)) :builtin false)))))
                          (assoc :editor {:notice :agents/saved}))))
    state))

(rf/reg-view*
 ::preview
 (fn [props]
   (r/with-let [state* (r/atom (merge {:directory directory-fixture} props))]
     [ds/theme (:preview-theme props)
      [ds/settings-preview
       {:content [view/render (i18n/translator :en) (:directory @state*) (:editor @state*)
                  #(swap! state* preview-event %)]}]])))

(def scenes
  (pb/module-scenes
   {:app-ns "my-agent-web" :module-id :agents :component ::preview
    :title "Settings · Agents" :scope :page
    :states [[:directory {}]
             [:copy-learning {:editor {:draft (model/copy-draft
                                               (model/find-agent directory-fixture "learn-teach")
                                               (:tools directory-fixture))}}]
             [:confirm-delete {:editor {:confirm-delete "agent-review"}}]
             [:loading {:directory {:status :loading}}]
             [:load-error {:directory {:status :error}}]]}))
