(ns com.zihao.my-agent-missionary.graph-extract.select-batch
  "The whole black box in one cell: what was extracted, what was not, what is next.

   Its answer is the shared `coverage` value *and* the batch, not a position,
   because two readers ask the same question. A Thread page wants
   covered/uncovered for one source; the pipeline wants the next batch of
   uncovered messages. Both call `plan`, which is pure, so a page can never
   disagree with the pipeline about what is left — and the cell body is the only
   place that reads stored coverage, so the accounting has one owner.

   Coverage is per message because chat extraction records a fingerprint per
   message: `coverage.jsonl` is the checkpoint, and it is what makes a cancelled
   run resume at the next uncovered message instead of replaying finished ones.
   An entry belongs to the source that wrote it, so another source's identical
   fingerprint never counts as this source's progress.

   The value carries counts, never a per-message list. A per-message answer would
   be a diff of the live transcript against those fingerprints: the same read
   this cell already does, but a value that grows with the Thread and freezes
   today's slot granularity into a wire shape. Counts are enough for a page that
   says how much of a source is in the graph; a message-level badge would be a
   new key, not a reinterpretation of these.

   Everything already covered ends the graph with `:already_covered` — the
   answer a repeated click gets and the race a concurrent run on the same source
   can lose — and still carries the complete coverage, because that is the state
   the page asking the same question wants.

   `:next-batch` answers what is left *now*, so it shrinks as batches merge:
   covering one batch of four leaves 1 of 3. A run's own position — the one a
   panel shows and the one the orchestrator counts up — is the run's `:batch`,
   frozen when the run started.

   IO is injected: `:graph` is the `agent-graph` folder seam with an opened
   store, `{:store :coverage :coverage-of :coverage-batch}`. The cell never opens
   a store, chooses a data directory or knows which account it is writing."
  (:require [com.zihao.agent-graph.interface :as graph]
            [com.zihao.my-agent-missionary.graph-extract.contract :as contract]
            [missionary.core :as m]))

(defn- coverage-value
  "The shared `coverage` value of one source: counts, the next batch position and
   the state, from the numbers `coverage-of` already produced."
  [{:keys [slots covered-count uncovered-count covered-tokens uncovered-tokens]}
   batch-count]
  {:slots (count slots)
   :covered covered-count
   :uncovered uncovered-count
   :tokens {:covered covered-tokens :uncovered uncovered-tokens}
   :next-batch (when (pos? uncovered-count) {:index 1 :of batch-count})
   :state (cond
            (zero? covered-count) :pending
            (zero? uncovered-count) :complete
            :else :partial)})

(defn plan
  "One source's coverage and the oldest batch of uncovered slots.

   Pure, so the route that reports coverage and the pipeline that extracts call
   the same computation; `stored-entries` is every coverage entry of the
   account's graph, and only this source's are compared.

   Parameters:
   - `source-id` — chat source the slots came from.
   - `slots` — the source's coverage slots, oldest first.
   - `stored-entries` — coverage entries `{:chat-id :fp :tokens :folded-at}`.

   Returns: `{:coverage value :batch [slot …]}` when something is left, else
   `{:coverage value :refusal {:code :already_covered …}}`.

   Both of `:next-batch`'s numbers describe what is uncovered *at this call*:
   `:of` counts the batches those slots make, so covering one batch of four
   answers 1 of 3 on the next attempt. That is what makes it the honest answer to
   how much is left, and it is why it is not the position a panel shows while a
   run is in flight — the run freezes its own total in `extraction`'s `:batch`,
   which is the orchestrator's value, not this cell's."
  [source-id slots stored-entries]
  (let [mine (filter #(= source-id (:chat-id %)) stored-entries)
        comparison (graph/coverage-of slots mine)
        uncovered (:uncovered comparison)
        batches (graph/coverage-batch uncovered)
        coverage (coverage-value comparison (count batches))]
    (if-let [batch (first batches)]
      {:coverage coverage :batch batch}
      {:coverage coverage
       :refusal {:code :already_covered
                 :message "Every message this Thread taught is already in the graph."}})))

(defn select
  "Read this source's stored coverage and answer the batch, or the refusal that
   there is none."
  [{graph-resource :graph} {:keys [user-id source slots]}]
  (let [store (:store graph-resource)]
    (plan (:id source) slots ((:coverage graph-resource) store user-id))))

(def cell
  {:id :graph/select-batch
   :execution :missionary/task
   :doc "按消息指纹查覆盖记录，选最早一批未处理的回答。"
   :requires [:graph]
   :impl (fn [resources data]
           (m/sp (select resources data)))
   :schema {:input [:map
                    [:user-id :string]
                    [:source graph/source-schema]
                    [:slots [:vector contract/slot-schema]]]
            :output [:or
                     [:map
                      [:coverage graph/coverage-schema]
                      [:batch [:vector contract/slot-schema]]]
                     [:map
                      [:coverage graph/coverage-schema]
                      [:refusal graph/refusal-schema]]]}})
