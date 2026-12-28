(ns com.zihao.my-agent-missionary.graph-extract.merge
  "Apply one audited batch to the account graph, and say whether anything is left.

   Record coverage with each batch so the next run can skip processed messages.

   The merge rules are the brick's, not this cell's: unknown identity links
   create nodes, chains key by their premise set plus conclusion, a repeated
   same-source assertion is a no-op, cross-source assertions union provenance, and
   redundant derivations simplify. `merge-findings!` reads, plans and writes under
   one gate, so three extractors cannot interleave a merge; this cell only hands
   it the plan's inputs.

   There is no refusal branch. A merge is deterministic and the store's gate
   serializes writers, so a write that fails is infrastructure: it escapes to the
   seam, which reports a failed run. Answering a refusal here would turn a disk
   error into a product decision.

   Crash window, stated rather than papered over: `merge-findings!` appends nodes,
   then chains, then coverage, all inside one gated call. A process that dies
   between those appends leaves nodes without their coverage, so the next run
   reads that batch as uncovered and extracts it again. The propositions of the
   second attempt would duplicate the first attempt's nodes, because node identity
   comes from the Auditor's verdicts and a merge creates a node for every
   proposition the Auditor did not place. In practice the rerun's Auditor sees the
   first attempt's nodes in the graph and usually links them, so it converges —
   but convergence is a heuristic, not a guarantee, and the batch has no
   idempotency key to make it one. Making that guaranteed is a store or
   orchestrator decision (a per-batch id, or coverage written before the nodes),
   deliberately not taken here.

   `:remaining?` is the only thing the orchestrator loops on, and it is read from
   `coverage`'s `:next-batch`: this attempt is batch `index` of the `of` batches
   the *uncovered* slots make, so more than one means more to do. The cell does
   not recount the Thread; a second answer would be a second authority on what is
   left, and the run's own frozen position stays the orchestrator's.

   IO is injected:

   - `:graph` — the `agent-graph` folder seam with an opened store,
     `{:store :coverage-entries :merge-findings!}`.
   - `:extractions` — `(fn [run-id report] -> any)`, ignored, as in `extract`.
     One report goes out before the write (`:phase :merging`); the answer this
     cell returns is the run's own result, so nothing is reported after it.
   - `:clock` — `(fn [] -> epoch millis)`, so a merge's timestamps are the
     caller's fact and a test can pin them. The cell renders them in the spelling
     the portable family uses.
   - `:new-id` — `(fn [prefix] -> fresh line id)` for node (`\"n_\"`) and chain
     (`\"arg_\"`) lines. Randomness stays with the caller, as the brick's merge
     requires."
  (:require [com.zihao.agent-graph.interface :as graph]
            [com.zihao.my-agent-missionary.graph-extract.contract :as contract]
            [missionary.core :as m]))

(defn timestamp
  "One epoch-millis instant in the portable family's spelling, e.g.
   `2026-11-06T08:53:45.985Z`."
  [millis]
  (str (java.time.Instant/ofEpochMilli millis)))

(defn- remaining?
  "Is anything after the batch this run took. `select-batch` fixes the position,
   so this never recounts the Thread."
  [coverage]
  (boolean (when-let [{:keys [index of]} (:next-batch coverage)]
             (< index of))))

(defn merge-graph
  "Merge one audited batch and answer what it wrote and whether more is left."
  [{graph-resource :graph extractions :extractions clock :clock new-id :new-id}
   {:keys [run-id user-id source coverage batch findings verdicts]}]
  (let [store (:store graph-resource)
        at (timestamp (clock))]
    (extractions run-id {:phase :merging :batch (:next-batch coverage)})
    {:merge-stats
     ((:merge-findings! graph-resource)
      store user-id (:id source) findings verdicts
      {:coverage ((:coverage-entries graph-resource) (:id source) batch at)
       ;; A chat source records coverage per message; the notes checkpoint
       ;; branch exists in the store and nothing here takes it.
       :notes? false
       :folded-at at
       :now at
       :new-id new-id})
     :remaining? (remaining? coverage)}))

(def cell
  {:id :graph/merge
   :execution :missionary/task
   :doc "合并知识与覆盖记录，返回统计和是否还有下一批。"
   :requires [:graph :extractions :clock :new-id]
   :impl (fn [resources data]
           (m/sp (merge-graph resources data)))
   :schema {:input [:map
                    [:run-id :string]
                    [:user-id :string]
                    [:source graph/source-schema]
                    [:coverage graph/coverage-schema]
                    [:batch [:vector contract/slot-schema]]
                    [:findings contract/findings-schema]
                    [:verdicts contract/verdicts-schema]]
            :output [:map
                     [:merge-stats contract/merge-stats-schema]
                     [:remaining? :boolean]]}})
