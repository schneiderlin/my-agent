(ns com.zihao.agent-graph.schema
  "The extraction contract both the Server and the browser speak.

   Three entities, one owner, one spelling:

   - `source` — which Thread an extraction read.
   - `coverage` — how much of that source is in the graph, and what the next
     batch is. The pipeline reads it for `:next-batch`; a page reads the counts.
     Keyed by source id where several are returned, the way the graph snapshot
     already keys `sessions` and `file-sources`.
   - `extraction` — one run of one source, from the click to its terminal state.
     A live row and a finished row are the same value; `status` says which.

   Nothing here is storage: `extraction` is what the Server's product database
   and its in-memory live registry both hold, and what `GET /api/graph/status`
   answers with, so a client never sees one shape while it runs and another
   after it ends.

   The namespace is `.cljc` and depends on malli plus clojure core only, because
   the browser decodes these values with the same definitions the Server
   validates them with: one shape, two runtimes. IO — JSON, SQLite, Missionary —
   stays out, or the browser could not load it."
  (:require [malli.core :as m]))

(defn- enum
  "A `:enum` schema over `values`, in name order so the schema prints the same
   way every time. The set stays the one authority on what the values are."
  [values]
  (into [:enum] (sort-by name values)))

;; ── vocabularies ────────────────────────────────────────────────────────────

(def source-kinds
  "Sources an extraction can read. Chat only for now: notes import is out of
   scope, so a `:note` source is not a value this contract admits."
  #{:chat})

(def extraction-statuses
  "Every status a run can hold, live or terminal."
  #{:running :completed :failed :cancelled})

(def terminal-statuses
  "The statuses a finished run holds. A terminal run never becomes live again:
   a retry starts a new one."
  #{:completed :failed :cancelled})

(def extraction-phases
  "Where a live run is. `:queued` exists because starting is a step: the model
   slots are resolved first, and a run that cannot start is over before any
   phase began."
  #{:queued :extracting :auditing :merging})

(def coverage-states #{:pending :partial :complete})

(def refusal-codes
  "What a run can end on without being an infrastructure fault.

   A refusal is an answer, not an error: the graph returns it as data and the
   seam that ran the graph decides whether it becomes a route's status, a
   retryable run row, or an exit code. Anything not in this set is
   infrastructure and escapes instead."
  #{:graph_models_missing :nothing_to_extract :already_covered
    :extractor_failed :audit_failed :cancelled})

;; ── values ──────────────────────────────────────────────────────────────────

(def source
  "One Thread, as its extraction freezes it. `:label` is the title at the time
   of extraction, so a renamed or archived Thread still renders."
  [:map
   [:kind (enum source-kinds)]
   [:id :string]
   [:label [:maybe :string]]])

(def batch-position
  "Where one attempt stands among batches, 1-based: `index` is the batch being
   extracted, `of` how many there are.

   The shape says nothing about how `of` is counted, because this value has two
   producers and they answer differently. `coverage`'s `:next-batch` is computed
   over what is *uncovered now*, so a source that first answered 1 of 4 answers
   1 of 3 after one merge: it shrinks as the source is covered.
   `extraction`'s `:batch` is the run's own total, frozen when the run started,
   with the orchestrator counting up against it. A page that must never move
   backwards reads the run's; one that says how much is left reads the
   coverage's."
  [:map
   [:index :int]
   [:of :int]])

(def coverage
  "One source's extraction coverage, counts only.

   `:slots` counts the source's extractable messages, `:covered` the ones the
   account's graph already recorded, `:next-batch` the batch a run would take
   next (nil when nothing is left).

   `:next-batch` is answered from the uncovered messages of the moment, so both
   its `:index` and its `:of` describe what is left now: covering one batch of
   four leaves 1 of 3, not 2 of 4. The count that stays put for the length of a
   run belongs to the run, in `extraction`'s `:batch`.

   Per-message detail is deliberately absent: the stored coverage lines carry a
   fingerprint and no message id, and a shape that grew with the Thread would
   freeze today's message granularity."
  [:map
   [:slots :int]
   [:covered :int]
   [:uncovered :int]
   [:tokens [:map [:covered :int] [:uncovered :int]]]
   [:next-batch [:maybe batch-position]]
   [:state (enum coverage-states)]])

(def stage
  "What one model stage of a run has done so far. `:steps` stays opaque: the
   panel counts turns today, and cost accounting can add keys to a step without
   a second shape here."
  [:map
   [:model [:maybe :string]]
   [:steps [:vector :map]]])

(def extraction
  "One run of one source.

   `:phase` and `:batch` describe a live run and are absent on a terminal one;
   `:ended-at` and the terminal `:status` are the reverse. Everything else is
   identical in both, which is the point: a row that finishes does not change
   shape while a page is looking at it.

   `:batch` is the run's total, frozen when the run started, and the orchestrator
   counts attempts up against it — that is the position a panel shows, and it
   never moves backwards. `coverage`'s `:next-batch` is not this value: it is
   recomputed over what is still uncovered, so it shrinks with each merged
   batch."
  [:map
   [:id :string]
   [:source source]
   [:status (enum extraction-statuses)]
   [:phase [:maybe (enum extraction-phases)]]
   [:batch [:maybe batch-position]]
   [:stage-turns {:optional true} :int]
   [:tool-requests {:optional true} :int]
   [:started-at :int]
   [:ended-at [:maybe :int]]
   [:stages [:map
             [:extractor {:optional true} stage]
             [:auditor {:optional true} stage]]]
   [:code [:maybe :keyword]]
   [:error [:maybe :string]]
   [:retryable :boolean]])

(def refusal
  "A run's own answer for a failure it expected, as data.

   `:status` travels along when the refusal came from a dependency that already
   knows the HTTP status it maps to; a graph run reads the code alone."
  [:map
   [:code (enum refusal-codes)]
   [:message :string]
   [:status {:optional true} :int]])

;; ── reads both sides need ───────────────────────────────────────────────────

(defn terminal?
  [extraction]
  (contains? terminal-statuses (:status extraction)))

(defn live?
  [extraction]
  (not (terminal? extraction)))

(defn elapsed-ms
  "How long a run has taken: up to `ended-at` for a finished one, up to `now`
   for a live one. Never negative, so a clock that disagrees with the Server
   cannot render a negative duration."
  [extraction now-ms]
  (max 0 (- (or (:ended-at extraction) now-ms) (:started-at extraction))))

(defn valid?
  "Does `value` conform to `schema`. The one read every caller of this namespace
   shares: a route validating a body, a cell validating a model submission, a
   test pinning a fixture."
  [schema value]
  (m/validate schema value))
