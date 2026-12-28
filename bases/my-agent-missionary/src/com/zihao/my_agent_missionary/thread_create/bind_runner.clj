(ns com.zihao.my-agent-missionary.thread-create.bind-runner
  "Where one Thread runs.

   This is the step that decides whether the target exists at all: the Runner has
   to be online, the directory has to be one it still reports, and a preset the
   caller named has to be one that Runner offers for this directory. An offline
   Runner and an unknown directory are refusals with the codes the directory
   authority already raises (409 at the route); an unknown preset is
   `:invalid_agent_preset` (422).

   The preset is also read for its shape here, because a preset is a name: an
   empty one, an over-long one or a number is the `:invalid_session` a malformed
   request has always been answered with, and no preset list is read for it.
   Whether a preset belongs to this Agent at all is a model question — an Agent
   that owns its model is the only kind that takes one — so
   `:thread/freeze-model` decides it.

   IO is injected: `:directory` is `(fn [runner-id workdir] binding)`, the
   account's directory authority already bound to the caller's account.
   `:presets` is the report for this request, empty unless a preset was named."
  (:require [com.zihao.my-agent-missionary.cell-workflow :as cell-workflow]
            [missionary.core :as m]))

(defn- preset-name?
  "A preset is a name the Runner reports: a non-empty string, bounded like any
   other caller-supplied label."
  [value]
  (and (string? value) (<= 1 (count value) 256)))

(defn- bind-runner
  [{:keys [directory]} {:keys [runner-id workdir preset-id presets]}]
  (if-not (or (nil? preset-id) (preset-name? preset-id))
    {:refusal {:code :invalid_session
               :status 400
               :message "A preset is a name the Runner reports for this directory."}}
    (let [binding (directory runner-id workdir)
          offered (when preset-id (into #{} (map :id) presets))]
      (if (and preset-id (not (contains? offered preset-id)))
        {:refusal {:code :invalid_agent_preset
                   :status 422
                   :message "This Runner offers no such preset for this directory."}}
        {:binding binding}))))

(def cell
  {:id :thread/bind-runner
   :execution :missionary/task
   :doc "核对账户可用的 Runner 目录和该目录提供的预设。"
   :requires [:directory]
   :impl (fn [resources data]
           (m/via m/blk
             (cell-workflow/guard #(bind-runner resources data))))
   :schema {:input [:map
                    [:runner-id :string]
                    [:workdir :string]
                    [:presets [:vector :map]]
                    [:preset-id {:optional true} :any]]
            :output [:or
                     [:map
                       [:binding
                        [:map
                         [:runner-id :string]
                         [:workdir :string]]]]
                     cell-workflow/refused]}})
