(ns com.zihao.my-agent-missionary.thread-create.read-runner-context
  "What one directory carries.

   A Runner reads the directory it was pointed at and answers three things: the
   AGENTS.md file it found there, the shell instructions the platform needs, and
   the skill packages it can read. A Thread replays what this answer was, so it is asked
   once at creation and frozen — later edits on the Runner reach new Threads only.

   `:query-runner` returns a cold task. An unavailable directory report takes
   precedence over an invalid Agent or model. Missing coordinates leave the
   request to the normal validator without making a query.

   The reply's shape is the Runner's own (`my-agent-runner.runtime/local-context`,
   sent as `:context`), and this schema is written from that producer: a reply
   this cell cannot describe is a Runner the Server does not understand, not a
   creation to guess at."
  (:require [com.zihao.my-agent-missionary.cell-workflow :as cell-workflow]
            [missionary.core :as m]))

(defn- read-context [runner-context]
  (let [{:keys [agents_md shell_instructions skills plugin_tools]} runner-context]
    ;; Keys are present even when the Runner has nothing to report: the
    ;; config freezes what the answer was, not which keys it happened to carry.
    {:context {:agents_md agents_md
               :shell_instructions shell_instructions
               :skills (vec skills)
               :plugin-tools (if (vector? plugin_tools) plugin_tools [])}}))

(def cell
  {:id :thread/read-runner-context
   :execution :missionary/task
   :doc "先取目录上下文，仅指定预设时再取列表。坐标不全则跳过，查询失败时拒绝创建。"
   :requires [:query-runner]
   :impl (fn [resources data]
           (m/sp
             (try
               (let [{:keys [runner_id workdir preset_id]} data
                     query (:query-runner resources)
                     ask? (and (string? runner_id) (seq runner_id) (string? workdir) (seq workdir))
                     reply (when ask? (m/? (query runner_id :context {:workdir workdir})))
                     presets (when (and ask? preset_id)
                               (:presets (m/? (query runner_id :agent-presets {:workdir workdir}))))]
                 (assoc (read-context reply) :presets (vec presets)))
               (catch clojure.lang.ExceptionInfo e
                 (cell-workflow/guard #(throw e))))))
   :schema {:input :map
            :output [:or
                     [:map
                      [:presets [:vector :map]]
                       [:context
                        [:map
                         ;; The file the Runner read, because a Thread freezes
                         ;; the path beside the text.
                         [:agents_md
                          [:maybe
                           [:map
                            [:path :string]
                            [:content :string]]]]
                         [:shell_instructions [:maybe :string]]
                         [:skills [:vector :map]]
                         [:plugin-tools [:vector :any]]]]]
                     cell-workflow/refused]}})
