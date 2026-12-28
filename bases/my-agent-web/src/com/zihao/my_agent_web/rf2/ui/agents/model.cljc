(ns com.zihao.my-agent-web.rf2.ui.agents.model
  (:require [clojure.string :as str]
            [com.zihao.agent-rf2-chat-surface.interface :as chat-surface]
            [com.zihao.re-frame-runtime.interface :as paths]))

(def root-path (paths/module-root :agents))
(def directory-path (paths/field-path root-path :directory))
(def editor-path (paths/field-path root-path :editor))
(def api-path "/api/agents")
(def name-limit 80)
(def prompt-limit 16000)

(defn available? [db]
  (and (= :authenticated (get-in db [:server-session :status]))
       (chat-surface/capability? db :agent-directory)))

(defn find-agent [directory id]
  (some #(when (= id (:id %)) %) (:agents directory)))

(defn selection
  "Resolve only an unset selection to the directory default. An explicit id is
   never substituted, even when the directory no longer contains it."
  [directory agent-id rejected-id]
  (let [id (or agent-id (:default-agent-id directory))
        stale? (boolean (and id (or (= rejected-id id)
                                    (and (= :success (:status directory))
                                         (not (find-agent directory id))))))]
    {:id id
     :stale? stale?
     :valid? (boolean (and (= :success (:status directory))
                           (find-agent directory id) (not stale?)))}))

(defn rejected-agent? [error]
  (and (= 422 (:http-status error))
       (contains? #{"invalid_agent" "invalid-agent" :invalid_agent :invalid-agent}
                  (get-in error [:response-body :error :code]))))

(defn copy-draft [agent tools]
  {:mode :copy
   :source-id (:id agent)
   :name (:name agent)
   :prompt (:prompt agent)
   :tool-ids (filterv (set (map :id tools)) (:tool-ids agent))})

(defn validate [tools {:keys [name prompt tool-ids]}]
  (let [agent-name (str/trim (or name ""))
        available (set (map :id tools))]
    (cond
      (str/blank? agent-name) {:error :agents/name-required}
      (str/blank? prompt) {:error :agents/prompt-required}
      (> (count agent-name) name-limit) {:error :agents/name-too-long}
      (> (count prompt) prompt-limit) {:error :agents/prompt-too-long}
      (not-every? available tool-ids) {:error :agents/tools-unavailable}
      :else {:body {:name agent-name :prompt prompt :tool-ids (vec (distinct tool-ids))}})))
