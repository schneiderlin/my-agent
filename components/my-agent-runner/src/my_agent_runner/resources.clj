(ns my-agent-runner.resources
  "Runner-owned skill catalog and on-demand catalog skill bodies."
  (:require [my-agent-runner.local-context :as context]
            [my-agent-runner.plugins :as plugins]))

(defn catalog [workdir home plugin-dir]
  (let [tools (if plugin-dir (plugins/declarations plugin-dir) [])
        local (context/available-skills workdir home "")
        taken (set (map :name local))
        bundled (plugins/skill-rows plugin-dir tools)
        counts (frequencies (map :name bundled))]
    {:plugin-tools tools
     :skills (into local (filter #(and (not (taken (:name %))) (= 1 (counts (:name %))))) bundled)}))

(defn- completion-skill [skill]
  (-> skill
      (update :scope name) (update :source name)
      ;; Wire keys are snake_case field names: @alias is LLM-path-only
      ;; (BEP-038) and does not apply to JSON interchange.
      (assoc :display_name (:name skill) :short_description (:description skill)
             :enabled true :allow_implicit_invocation true)))

(defn snapshot
  "Explicit catalog paths select current skill bodies. Chat input is not parsed."
  [workdir home {:keys [paths plugin-dir] :or {paths []}}]
  (let [skills (mapv completion-skill (:skills (catalog workdir home plugin-dir)))]
    (when-not (and (vector? paths) (every? string? paths)
                   (every? (set (map :path skills)) paths))
      (throw (ex-info "Requested skill path is not in the current catalog" {:code :unknown_skill})))
    {:skills skills
     :skill_files (->> skills
                       (filter #(contains? (set paths) (:path %)))
                       (mapv (fn [skill] {:path (:path skill) :content (slurp (:path skill))})))}))
