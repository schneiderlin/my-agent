(ns my-agent-runner.protocol
  "Product machine-call adapter. Raw structured results are never rendered here."
  (:require [clojure.string :as str]))

(def tool-kinds
  {"read_file" :read "read" :read "write_file" :write "write" :write
   "grep" :grep "glob" :glob
   "edit_file" :edit "edit" :edit
   "apply_patch" :apply-patch "read_memory" :read-memory "edit_memory" :edit-memory
   "bash" :bash "bash_status" :bash-status "bash_kill" :bash-kill
   "execution_status" :execution-status "execution_cancel" :execution-cancel
   "switch_worktree" :switch-worktree
   "view_media" :view-media "render_media" :render-media})

(defn request [{:keys [session-id turn-id workdir call unified_execution runner_plugin_id]}]
  (let [kind (get tool-kinds (:name call))
        args (:args call)]
    (when-not (and (every? #(and (string? %) (not (str/blank? %))) [session-id workdir])
                   (map? call) (string? (:id call))
                   (string? (:name call)) (not (str/blank? (:name call))) (map? args))
      (throw (ex-info "Invalid Runner machine request" {:code :invalid_execution_request})))
    (cond
      (and (nil? kind) (string? runner_plugin_id))
      {:thread-id session-id :turn-id (str (or turn-id "")) :workdir workdir
       :unified-execution? true
       :tool {:kind :runner-plugin :name (:name call) :plugin-id runner_plugin_id :args args}}

      (or runner_plugin_id (nil? kind))
      {:tool {:kind :unsupported}}

      :else
      (let [args (into {} (map (fn [[k v]] [(keyword (name k)) v])) args)]
        {:thread-id session-id :turn-id (str (or turn-id "")) :workdir workdir
         :unified-execution? (true? unified_execution)
         :tool (merge
                 (into {} (map (fn [[k v]] [(keyword (str/replace (name k) "_" "-")) v])) args)
                 {:kind kind}
                 (when-not (#{:apply-patch :read-memory :edit-memory} kind)
                   {:path (or (:file_path args) (:path args))})
                 (when (:env args) {:env (into {} (map (fn [[k v]] [(name k) v])) (:env args))}))}))))
