(ns com.zihao.my-agent-web.rf2.ui.knowledge-graph.fixtures)

(defn- proposition
  [id name statement source message]
  {:id id
   :name name
   :statement statement
   :aliases []
   :created-at "2026-10-20T08:00:00Z"
   :provenance [{:chat-id source :message-id message}]})

(def propositions
  [(proposition "n_01" "Event loop" "JavaScript executes queued work on a single event loop." "thread-runtime" "entry-11")
   (proposition "n_02" "Task queue" "Tasks wait until the current stack is empty." "thread-runtime" "entry-14")
   (proposition "n_03" "Microtask checkpoint" "Microtasks drain before the next task is selected." "thread-runtime" "entry-18")
   (proposition "n_04" "Promise callback" "Promise reactions are scheduled as microtasks." "thread-runtime" "entry-21")
   (proposition "n_05" "Rendering opportunity" "Browsers may render between tasks after microtasks finish." "thread-runtime" "entry-24")
   (proposition "n_06" "Frame budget" "A 60 Hz display leaves roughly 16.7 ms for each frame." "thread-performance" "entry-31")
   (proposition "n_07" "Long task" "A long main-thread task delays input and rendering." "thread-performance" "entry-34")
   (proposition "n_08" "Interaction latency" "Queued input cannot run while the main thread is blocked." "thread-performance" "entry-38")
   (proposition "n_09" "Chunking" "Breaking work into tasks creates opportunities to handle input." "thread-performance" "entry-42")
   (proposition "n_10" "Web Worker" "A worker can execute CPU-heavy JavaScript away from the main thread." "thread-performance" "entry-47")
   (proposition "n_11" "Structured clone" "Worker messages copy most values with the structured clone algorithm." "thread-workers" "entry-51")
   (proposition "n_12" "Transferable buffer" "Transferring an ArrayBuffer moves ownership without copying bytes." "thread-workers" "entry-54")
   (proposition "n_13" "Worker isolation" "Workers cannot directly access the document DOM." "thread-workers" "entry-57")
   (proposition "n_14" "Message boundary" "Worker coordination crosses an asynchronous message boundary." "thread-workers" "entry-60")
   (proposition "n_15" "OffscreenCanvas" "OffscreenCanvas can move supported rendering work into a worker." "thread-workers" "entry-64")])

(def chains
  [{:id "arg_01" :premises ["n_01"] :conclusion "n_02"}
   {:id "arg_02" :premises ["n_03"] :conclusion "n_05"}
   {:id "arg_03" :premises ["n_04"] :conclusion "n_03"}
   {:id "arg_04" :premises ["n_06" "n_07"] :conclusion "n_08"}
   {:id "arg_05" :premises ["n_07"] :conclusion "n_09"}
   {:id "arg_06" :premises ["n_10" "n_13"] :conclusion "n_14"}
   {:id "arg_07" :premises ["n_11"] :conclusion "n_12"}
   {:id "arg_08" :premises ["n_10" "n_15"] :conclusion "n_06"}])

(def implication-nodes
  [{:id "arg_04" :name "⟹" :statement "Frame budget + Long task ⟹ Interaction latency"}
   {:id "arg_06" :name "⟹" :statement "Web Worker + Worker isolation ⟹ Message boundary"}
   {:id "arg_08" :name "⟹" :statement "Web Worker + OffscreenCanvas ⟹ Frame budget"}])

(def edges
  [{:from "n_01" :to "n_02"}
   {:from "n_03" :to "n_05"}
   {:from "n_04" :to "n_03"}
   {:from "n_06" :to "arg_04"}
   {:from "n_07" :to "arg_04"}
   {:from "arg_04" :to "n_08"}
   {:from "n_07" :to "n_09"}
   {:from "n_10" :to "arg_06"}
   {:from "n_13" :to "arg_06"}
   {:from "arg_06" :to "n_14"}
   {:from "n_11" :to "n_12"}
   {:from "n_10" :to "arg_08"}
   {:from "n_15" :to "arg_08"}
   {:from "arg_08" :to "n_06"}])

(def logical-edges
  [{:from "n_01" :to "n_02"}
   {:from "n_03" :to "n_05"}
   {:from "n_04" :to "n_03"}
   {:from "n_06" :to "n_08"}
   {:from "n_07" :to "n_08"}
   {:from "n_07" :to "n_09"}
   {:from "n_10" :to "n_14"}
   {:from "n_13" :to "n_14"}
   {:from "n_11" :to "n_12"}
   {:from "n_10" :to "n_06"}
   {:from "n_15" :to "n_06"}])

(def snapshot
  {:nodes (vec (concat propositions implication-nodes))
   :propositions propositions
   :edges edges
   :logical-edges logical-edges
   :imp-links [{:id "arg_04" :premises ["n_06" "n_07"] :conclusion "n_08"}
               {:id "arg_06" :premises ["n_10" "n_13"] :conclusion "n_14"}
               {:id "arg_08" :premises ["n_10" "n_15"] :conclusion "n_06"}]
   :chains chains
   :clusters [{:id "thread-runtime"
               :label "JavaScript runtime foundations"
               :members ["n_01" "n_02" "n_03" "n_04" "n_05"]}
              {:id "thread-performance"
               :label "Responsive main-thread performance"
               :members ["n_06" "n_07" "n_08" "n_09" "n_10" "arg_04" "arg_08"]}
              {:id "thread-workers"
               :label "Worker boundaries and transfer"
               :members ["n_11" "n_12" "n_13" "n_14" "n_15" "arg_06"]}]
   :sessions {"thread-runtime" "JavaScript runtime foundations"
              "thread-performance" "Responsive main-thread performance"
              "thread-workers" "Worker boundaries and transfer"}
   :file-sources {}})

(def empty-snapshot
  {:nodes [] :propositions [] :edges [] :logical-edges [] :imp-links []
   :chains [] :clusters [] :sessions {} :file-sources {}})

(def active-extractions
  [{:id "thread-runtime:1"
    :source {:id "thread-runtime" :kind "chat" :label "JavaScript runtime foundations"}
    :status "running"
    :phase "auditing"
    :batch {:index 2 :of 4}
    :stage-turns 1
    :tool-requests 3
    :started-at 1792453800000
    :stages {:extractor {:model "claude-sonnet-5" :steps [{} {}]}
            :auditor {:model "gpt-5.2" :steps [{}]}}}])

(def extraction-history
  [{:id "thread-performance:1792450200000"
    :source {:id "thread-performance" :kind "chat" :label "Responsive main-thread performance"}
    :status "completed"
    :started-at 1792450200000
    :ended-at 1792450383000
    :stages {:extractor {:model "claude-sonnet-5" :steps [{} {}]}
             :auditor {:model "gpt-5.2" :steps [{}]}}}
   {:id "thread-workers:1792446600000"
    :source {:id "thread-workers" :kind "chat" :label "Worker boundaries"}
    :status "failed"
    :started-at 1792446600000
    :ended-at 1792446647000
    :error "Auditor · Batch 2 · Turn 3: Model request timed out"
    :retryable true
    :stages {:extractor {:model "claude-sonnet-5" :steps [{}]}
             :auditor {:model "gpt-5.2" :steps []}}}
   {:id "thread-workers:1792444500000"
    :source {:id "thread-workers" :kind "chat" :label "Worker boundaries"}
    :status "failed"
    :started-at 1792444500000
    :ended-at 1792444547000
    :error "Earlier request failed."
    :retryable true}
   {:id "thread-cancelled:1792443000000"
    :source {:id "thread-cancelled" :kind "chat" :label "Browser rendering pipeline"}
    :status "cancelled"
    :started-at 1792443000000
    :ended-at 1792443029000
    :retryable true
    :stages {:extractor {:model "claude-sonnet-5" :steps [{}]}
             :auditor {:model "unknown" :steps []}}}])
