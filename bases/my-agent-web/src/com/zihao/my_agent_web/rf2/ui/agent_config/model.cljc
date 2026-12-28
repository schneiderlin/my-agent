(ns com.zihao.my-agent-web.rf2.ui.agent-config.model
  (:require
   [clojure.string :as str]
   [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
   [com.zihao.agent-rf2-chat-surface.interface.thread :as chat-model]
   [com.zihao.my-agent-web.rf2.ui.runner-picker.model :as runner-picker]))

(def default-agent-id "kimi")
(def skills-resource ::skills)
(def ui-path [:ui :agent-config])
(def back-to-threads-action "agent-config/back-to-threads")
(def set-agent-action "agent-config/set-agent")
(def set-workdir-action "agent-config/set-workdir")
(def toggle-action "agent-config/set-included")
(def refresh-action "agent-config/refresh")

(defn normalize-id
  [value]
  (cond
    (keyword? value) (name value)
    (string? value) (not-empty (str/trim value))
    (some? value) (str value)
    :else nil))

(defn resource-query
  [agent-id runner-id workdir-id]
  (let [agent-id (or (normalize-id agent-id) default-agent-id)
        runner-id (normalize-id runner-id)
        workdir-id (normalize-id workdir-id)]
    {:resource skills-resource
     :params (cond-> {:agent-id agent-id
                      :workdir-id workdir-id}
               runner-id (assoc :runner-id runner-id))}))

(defn runner-options
  [db]
  (if (:split-server? db)
    (mapv (fn [runner]
            {:id (normalize-id (:id runner))
             :display-name (:display-name runner)
             :online? (true? (:online? runner))
             :directories (vec (keep normalize-id (:directories runner)))})
          (:runners db))
    []))

(defn workdir-options
  [db runner-id]
  (if (:split-server? db)
    (let [runner (some #(when (= (normalize-id (:id %)) (normalize-id runner-id)) %)
                       (:runners db))]
      (mapv (fn [path] {:id path :name path :path path})
            (keep normalize-id (:directories runner))))
    (vec (or (:workdirs db) []))))

(defn selected-runner-id
  [db]
  (when (:split-server? db)
    (let [online-runner-ids (set (keep #(when (runner-picker/selectable? %)
                                          (normalize-id (:id %)))
                                       (:runners db)))
          ui-runner-id (normalize-id (get-in db (conj ui-path :runner-id)))
          active-runner-id (normalize-id (:runner-id (chat-model/resolved-active-thread db)))]
      (or (online-runner-ids ui-runner-id)
          (online-runner-ids active-runner-id)
          (runner-picker/first-selectable-id (:runners db))))))

(defn selected-workdir-id
  [db runner-id]
  (let [workdirs (workdir-options db runner-id)
        workdir-ids (set (keep (comp normalize-id :id) workdirs))
        ui-workdir-id (normalize-id (get-in db (conj ui-path :workdir-id)))
        active-workdir-id (some-> (chat-model/resolved-active-thread db)
                                  chat-model/thread-workdir-id
                                  normalize-id)]
    (or (workdir-ids ui-workdir-id)
        (workdir-ids active-workdir-id)
        (some-> workdirs first :id normalize-id))))

(defn current-resource-query
  [db]
  (let [ui (get-in db ui-path)
        runner-id (selected-runner-id db)
        workdir-id (selected-workdir-id db runner-id)]
    (when workdir-id
      (resource-query (:agent-id ui) runner-id workdir-id))))

(defn- normalize-skill
  [skill]
  (let [skill-name (str (or (:name skill) ""))]
    {:name skill-name
     :display-name (str (or (:display-name skill) skill-name))
     :description (str (or (:description skill) ""))
     :short-description (str (or (:short-description skill)
                                 (:description skill)
                                 ""))
     :path (str (or (:path skill) ""))
     :scope (some-> (:scope skill) name)
     :included? (true? (:included skill))
     :allow-implicit-invocation?
     (not (false? (:allow-implicit-invocation skill)))
     :source (some-> (:source skill) name)}))

(defn render-model
  [db resource-state]
  (let [ui (get-in db ui-path)
        requested-agent-id (or (normalize-id (:agent-id ui)) default-agent-id)
        requested-runner-id (selected-runner-id db)
        requested-workdir-id (selected-workdir-id db requested-runner-id)
        data (:data resource-state)
        status (:status resource-state)
        load-error (or (:error resource-state)
                       (:refresh-error resource-state))
        capabilities (:capabilities (chat-surface/host-config db))
        capability? (contains? capabilities :agent-skills-config)
        skills (mapv normalize-skill (or (:skills data) []))
        resolved-agent-id (or (normalize-id (:agent-type data)) requested-agent-id)
        resolved-workdir-id (or (normalize-id (:workdir-id data))
                                requested-workdir-id)
        runners (runner-options db)
        workdirs (workdir-options db requested-runner-id)
        included-count (count (filter :included? skills))
        page-state (cond
                     (not capability?) :unavailable
                     (empty? workdirs) :needs-workdir
                     (= :error status) (if (seq skills) :ready :error)
                     (and (nil? data) (or (nil? status) (= :idle status)
                                          (= :loading status)))
                     :loading
                     (= :fetching status) :refreshing
                     :else :ready)]
    {:state page-state
     :capability? capability?
     :agent-id resolved-agent-id
     :runner-id requested-runner-id
     :workdir-id resolved-workdir-id
     :workdir-path (str (or (:workdir-path data) ""))
     :agent-options (vec (or (:agent-options db) []))
     :runners runners
     :workdirs workdirs
     :skills skills
     :included-count included-count
     :total-count (count skills)
     :pending-paths (or (:pending-paths ui) #{})
     :command-error (:command-error ui)
     :load-error load-error
     :empty? (and (= :ready page-state) (empty? skills))}))

(defn command-target
  [db]
  (let [runner-id (selected-runner-id db)]
    {:agent-id (or (normalize-id (get-in db (conj ui-path :agent-id)))
                   default-agent-id)
     :runner-id runner-id
     :workdir-id (selected-workdir-id db runner-id)}))
