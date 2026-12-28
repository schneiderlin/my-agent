(ns my-agent-runner.schema
  "Named shapes for the data this Runner hands around.

   These are not validation gates. A Clojure map takes any key, and rejecting
   data at a boundary would turn a shape question into a failed tool call. They
   exist so one concept has one name: a producer and a consumer both point at
   `::process-snapshot` instead of repeating eleven key names, a projection is
   derived from the full shape instead of copied, and `my-agent-runner.schema-test`
   compares every real value's key set against its schema so a rename cannot
   quietly drift."
  (:require [malli.core :as m]
            [malli.util :as mu]))

(def process-snapshot
  "One process at one instant, plus the output window this read asked for.
   Returned by start, read, await and kill."
  [:map
   [:id :string]
   [:status [:enum :running :completed :failed :killed]]
   [:exit-code {:optional true
                :description "Exit status; nil while the command still runs."}
    [:maybe :int]]
   [:signal {:optional true
             :description "Which signal ended the run, when one did."}
    [:maybe [:enum :term :kill :terminate-job]]]
   [:shell {:optional true
            :description "Windows shell identity ({:family :path}); nil on POSIX."}
    [:maybe [:map [:family :string] [:path :string]]]]
   [:output {:description "The window itself: UTF-8 text, character-boundary safe."}
    :string]
   [:next-offset {:description "Absolute byte position where the next read continues."}
    :int]
   [:dropped-before {:description "Bytes before this window that are no longer recoverable."}
    :int]
   [:leftover-processes {:optional true
                         :description "Descendants still alive after the command ended."}
    [:maybe :int]]
   [:output-error {:optional true
                   :description "Why the output reader stopped, when it failed."}
    [:maybe :string]]
   [:monitor-error {:optional true
                    :description "Why cleanup or group supervision failed, when it did."}
    [:maybe :string]]])

(def process-status-view
  "The slice a kernel cell is shown. A different concept from the snapshot: it is
   derived here so the two cannot drift apart."
  (mu/select-keys process-snapshot [:id :status :exit-code :signal :next-offset :dropped-before]))

(def process-limits
  "How much output is kept, how many processes run, how long a kill waits. Plain
   policy data: no live state."
  [:map
   [:running-buffer-bytes {:description "Bytes retained per running command."} :int]
   [:finished-buffer-bytes {:description "Bytes kept after a command ends."} :int]
   [:finished-limit {:description "How many finished processes stay addressable."} :int]
   [:max-running-per-thread {:description "Concurrent commands one Thread may own."} :int]
   [:kill-grace-ms {:description "Grace period between a term and a forceful kill."} :int]])

(def tool-config
  "Tool wiring the Runner ships with, kept apart from `::process-limits`: a
   shell family and the child-process environment are not process budgets."
  [:map
   [:shell-family {:optional true :description "Windows shell family (pwsh/powershell/cmd)."} [:maybe :string]]
   [:tool-env-options {:optional true :description "Environment policy for child processes."} :map]])

(def registry-config
  "The policy half of the process registry. The live half (entries, finished ids)
   is state, not data, so it is deliberately not modelled."
  [:map
   [:limits process-limits]
   [:tools tool-config]])

(def tool-result
  "What a machine call returns to the Server. `:output` is the text the model
   reads; everything beside it is for the host and the UI."
  [:map
   [:kind [:enum "succeeded" "failed" "cancelled"]]
   [:output {:optional true :description "Bounded window the model reads."} :string]
   [:message {:optional true :description "Failure text; the model reads this instead of :output."} :string]
   [:retryable {:optional true :description "False unless the same call could now succeed."} :boolean]
   [:truncated {:optional true :description "This return was trimmed to its budget."} :boolean]
   [:dropped-bytes {:optional true :description "Bytes omitted from this return."} :int]
   [:shell {:optional true
            :description "Process the return speaks about, for hosts and the UI."}
    process-snapshot]
   [:image {:optional true
            :description "Delivered image ({:name :media_type :data_base64})."}
    :map]])

(defn keys-of
  "Key set of a map schema, for drift tests."
  [schema]
  (set (map first (m/entries (m/deref schema)))))
