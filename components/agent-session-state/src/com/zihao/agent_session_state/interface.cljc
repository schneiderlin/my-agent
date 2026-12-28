(ns com.zihao.agent-session-state.interface
  "The wire contract shared by the Server and the browser.

   Nothing here does IO and nothing is JVM-only: this is the one brick the
   production CLJS build is allowed to require, so both sides fold session,
   model-request and row deltas with the same code instead of by inspection.

   - `ingest-session` folds a session snapshot/delta; its rules are documented
     on `com.zihao.agent-session-state.state`.
   - `combine-request` folds one model request's read model.
   - `ingest-rows` folds the sparse row maps used by the session index and the
     runner catalogue, where a nil row is a tombstone that never comes back.
     Its `field` argument names the payload key holding the row map
     (`:sessions`, `:runners`), because both streams publish the same patches
     under their own key.
   - `public-error` and `classify-failure` are the round-failure projection and
     taxonomy; see `com.zihao.agent-session-state.failure`.
   - `thread-reference`, `thread-label`, `thread-display` and `thread-chip` are
     the one way a Thread is named to a model or a reader; see
     `com.zihao.agent-session-state.thread-reference`."
  (:require [com.zihao.agent-session-state.failure :as failure]
            [com.zihao.agent-session-state.history :as history]
            [com.zihao.agent-session-state.index-state :as rows]
            [com.zihao.agent-session-state.model-request :as model]
            [com.zihao.agent-session-state.state :as state]
            [com.zihao.agent-session-state.thread-reference :as reference]
            [com.zihao.agent-session-state.threads :as threads]
            [com.zihao.agent-session-state.tool-result :as tool-result]))

;; ---------------------------------------------------------------------------
;; One model request's read model.

(defn combine-request
  "Folds a newer model-request delta into the read model accumulated so far.

  Parameters:
  - `a` — accumulated read model, or nil when nothing has been folded yet:
    - `:text` — assistant text streamed so far.
    - `:thinking` — reasoning streamed so far.
    - `:tool-calls` — map of tool-call id to that tool call.
  - `b` — newer delta with the same shape, or nil; a delta carries only the keys it
    actually advances.

  Returns: read model where `:text` and `:thinking` are concatenations of both
  sides, `:tool-calls` is merged by id (a later delta replaces only the fields it
  carries), and every other key takes the newer value."
  [a b]
  (model/combine a b))

;; ---------------------------------------------------------------------------
;; One round failure: trusted diagnostics and their public projection.
;; See `com.zihao.agent-session-state.failure`.

(def failure-trusted-key
  "Key holding a round error's trusted diagnostics (provider message, upstream
  body summary, exception type). Durable storage and Server logs keep it;
  `public-error` removes it from everything a reader can see."
  failure/trusted-key)

(def failure-kinds
  "Every classification `classify-failure` can return; see
  `com.zihao.agent-session-state.failure` for what each kind means."
  failure/kinds)

(defn trusted-error
  "Returns the trusted diagnostics of one round error, or nil."
  [error]
  (failure/trusted-error error))

(defn public-error
  "Projects one round error to its reader-visible form.

  Parameters:
  - `error` — a round `:error` map, or nil (also tolerates a pre-classification
    value).

  Returns: the same map without `failure-trusted-key`, so the trusted half never
  crosses a presentation boundary. Every reader-visible exit applies this: the
  published delta, a reloaded session, and a terminated session's error."
  [error]
  (failure/public-error error))

(defn retryable-failure?
  "Whether a failure of `kind` is worth retrying; credential, configuration and
  context-window failures are not."
  [kind]
  (failure/retryable? kind))

(defn classify-failure
  "Classifies one reader-visible round error for presentation.

  Parameters:
  - `error` — a round `:error` map after `public-error`, or nil.

  Returns: `{:kind … :retryable? … :facts {…}}`, where `:kind` is one of
  `failure-kinds` and `:facts` carries only reader-safe facts
  (`:category`, `:status-code`, `:provider`, `:stage`, `:compaction?`)."
  [error]
  (failure/classify error))

(defn failure-detail-line
  "One reader-safe technical line for a classified failure, or nil; e.g.
  `\"HTTP 401 · openai\"`."
  [facts]
  (failure/detail-line facts))

;; ---------------------------------------------------------------------------
;; One tool call's result envelope. See `com.zihao.agent-session-state.tool-result`.

(def tool-result-kinds
  "The three `:kind` values a tool result envelope can carry: `\"succeeded\"`,
  `\"failed\"` and `\"cancelled\"`. A reader must not infer an outcome from a
  payload's shape when this field is present."
  tool-result/kinds)

(defn tool-result?
  "Tests whether a value is already a tool result envelope.

  Parameters:
  - `value` — any committed tool output or live value.

  Returns: true when `value` is a map whose `:kind` is one of `tool-result-kinds`;
  false for a pre-envelope row, a bare payload or nil."
  [value]
  (tool-result/envelope? value))

(def tool-result-failure-prefix
  "Text prefix that marks a pre-envelope tool output as the loop's failure wording,
  `\"Tool failed: \"`. Committed history written before the envelope carries no
  `:kind`, so classifiers strip this prefix instead."
  tool-result/failure-prefix)

(def tool-result-interrupted-prefix
  "Text prefix that marks a pre-envelope tool output as interrupted,
  `\"Tool outcome unknown (execution_interrupted): \"`: the call was dispatched but
  no result came back, so the model must not assume the tool ran."
  tool-result/interrupted-prefix)

(defn tool-result-failure-message
  "Extracts the failure reason from one committed failure text.

  Parameters:
  - `text` — committed tool output, which may predate the envelope.

  Returns: the reason after `tool-result-failure-prefix` or
  `tool-result-interrupted-prefix`; nil when `text` is not a string or carries
  neither prefix (a plain successful output)."
  [text]
  (tool-result/failure-message text))

(defn tool-result-success?
  "Reports whether one committed tool output is a success.

  Parameters:
  - `value` — committed output: an envelope, a bare payload, or the loop's
    pre-envelope failure text.

  Returns: true for a `\"succeeded\"` envelope or a bare payload, false for a
  `\"failed\"`/`\"cancelled\"` envelope or a text carrying a failure prefix, and nil
  while no output exists yet."
  [value]
  (tool-result/success? value))

(defn tool-result-model-text
  "Projects one tool output to the text the model reads.

  Parameters:
  - `value` — an envelope, the loop's pre-envelope failure text, a shared
    cancellation explanation, or nil.

  Returns: the `:output` of a success, the prefixed `:message` of a failure, the
  `:message`/`:output` of a cancellation, the string itself for pre-envelope text,
  `\"\"` for nil, and `pr-str` of anything else."
  [value]
  (tool-result/model-text value))

(defn tool-result-model-message
  "Project a call and its committed output to a model journal entry, including inspection images."
  [call output]
  (tool-result/model-message call output))

(defn tool-result-succeeded
  "Builds a successful tool result envelope carrying model-facing text.

  Parameters:
  - `output` — the complete model-facing text; stringified, so a non-string value
    is passed through `str`.

  Returns: `{:kind \"succeeded\" :output \"...\"}`."
  [output]
  (tool-result/succeeded output))

(defn tool-result-valued
  "Builds a successful tool result envelope whose meaning is structured.

  Parameters:
  - `value` — structured payload for hosts and the browser; the Server later fills
    in its `:output` rendering because it owns JSON serialization.

  Returns: `{:kind \"succeeded\" :value value}` without `:output`."
  [value]
  (tool-result/valued value))

(defn tool-result-failed
  "Builds a business-failure tool result envelope.

  Parameters:
  - `message` — the failure reason shown to the model; nil-safe, stringified.
  - `code` — optional machine reason such as `execution_interrupted`, recorded as
    its `name`; omitted from the envelope when nil.

  Returns: `{:kind \"failed\" :message \"...\"}` with `:code` when supplied."
  ([message]
   (tool-result/failed message))
  ([message code]
   (tool-result/failed message code)))

(defn tool-result-cancelled
  "Builds a cancelled tool result envelope.

  Parameters:
  - `message` — the cancellation reason; the 0-arity form uses
    `\"Cancelled before tool execution.\"`.

  Returns: `{:kind \"cancelled\" :message \"...\"}`."
  ([]
   (tool-result/cancelled))
  ([message]
   (tool-result/cancelled message)))

;; ---------------------------------------------------------------------------
;; Session state: round shape, delta folding and load-time reconstruction.

(def cancellation-explanations
  "The two texts a cancelled tool call contributes to the journal, keyed by the
  cancellation record's reason: `:dispatched` (no result obtained, the tool may
  still be running) and `:not-dispatched` (the tool never ran)."
  state/cancellation-explanations)

(defn round-shell
  "The fields a freshly started round carries before any model result exists.

  Returns: `{:status :running :text \"\" :thinking \"\" :tool-calls {} :tools {}}`."
  []
  (state/round-shell))

(defn round-attrs-from-result
  "Derives the round fields implied by one committed model result, so a reloaded
  round means the same thing as one accumulated from streamed deltas.

  Parameters:
  - `result` — committed model result:
    - `:text` — assistant text; defaults to `\"\"`.
    - `:content` — content blocks whose `\"summary\"` entries make up `:thinking`.
    - `:tool-calls` — tool calls, keyed by `:id` in the returned `:tool-calls`.

  Returns: map with `:text`, `:thinking` and `:tool-calls`."
  [result]
  (state/round-attrs-from-result result))

(defn round-tools
  "Derives the tool nodes of a round from its committed result and durable outputs.

  Parameters:
  - `result` — committed model result whose `:tool-calls` seed the nodes.
  - `outputs` — map of tool-call id to committed output; a present id yields a
    `:completed` node carrying `:call` and `:output`.
  - `unresolved` — map of tool-call id to cancellation reason; a call with no
    output listed there yields a `:cancelled` node without `:output`.
  - `turn-status` — the turn's terminal status; a call with no output or
    cancellation inherits `:failed`/`:cancelled` from it.

  Returns: map of tool-call id to node; a call with no verdict yet has no node at
  all while the round is still running."
  [result outputs unresolved turn-status]
  (state/round-tools result outputs unresolved turn-status))

(defn append-round
  "Appends one committed model result and its paired tool outputs to a journal.

  Parameters:
  - `journal` — journal vector of `:assistant`/`:tool` message maps, or nil.
  - `result` — committed model result:
    - `:content` — assistant content blocks.
    - `:model` — recorded as the assistant message's `:client-id`.
    - `:tool-calls` — tool calls in call order.
  - `outputs` — map of tool-call id to committed output; those become `:tool`
    messages carrying model text and any inspection images.
  - `unresolved` — map of tool-call id to cancellation reason; those become `:tool`
    messages carrying `cancellation-explanations` text.

  Returns: new journal with the assistant message followed by one tool message per
  output or cancellation; calls with no verdict append nothing."
  [journal result outputs unresolved]
  (state/append-round journal result outputs unresolved))

(defn combine-session
  "Folds one session delta into the session map accumulated so far.

  Parameters:
  - `a` — accumulated session map, or nil. `:text`/`:thinking` at the top level
    append; `:turns` merge by turn id, `:rounds` by round id, `:tools` by tool id;
    every other key is replaced.
  - `b` — newer delta, or nil; may carry `:reset?` on a round to discard that
    round's accumulated state first.

  Returns: folded session map. A terminal `:failed`/`:cancelled` status also closes
  every still-running descendant turn, round and tool at that status."
  [a b]
  (state/combine a b))

(defn last-usage
  "Finds the latest model usage recorded in a reconstructed session.

  Parameters:
  - `session` — session map with `:turns` of rounds carrying `:result`/`:usage`.

  Returns: the usage of the highest turn and round that has one, or nil when no
  round recorded usage. Live loops publish later usage directly under
  `:last-usage`; this is the load-time bootstrap for older sessions."
  [session]
  (state/last-usage session))

(defn ingest-session
  "Folds one session payload published by the Server into a reader's session state.

  Parameters:
  - `state` — session map held by the reader.
  - `value` — payload:
    - `:kind` — `:snapshot` to replace the state with the payload minus `:kind`, or
      `:delta` to fold it through `combine-session`.

  Returns: the reader's new session map."
  [state value]
  (state/ingest state value))

;; ---------------------------------------------------------------------------
;; Associative row patches. Nil rows are tombstones; nil fields clear fields.

(defn combine-rows
  "Merges two sparse row patches without losing tombstones.

  Parameters:
  - `a` — accumulated rows map of id to fields, or nil.
  - `b` — newer patch of id to fields, or nil. A nil patch value is a tombstone
    (the row is gone); a map merges into the accumulated row so only the fields it
    carries change.

  Returns: merged rows map. A tombstoned id stays nil even if a later patch
  carries fields for it, because session ids are never reused."
  [a b]
  (rows/combine a b))

(defn snapshot-rows
  "Drops tombstones from a rows map, producing a fresh snapshot.

  Parameters:
  - `rows` — rows map of id to fields, with nil entries for deleted ids.

  Returns: the same map without the nil entries."
  [rows]
  (rows/snapshot rows))

(defn ingest-rows
  "Folds one row-collection payload into a reader's rows.

  Parameters:
  - `rows` — rows map held by the reader.
  - `field` — payload key carrying the row map: `:sessions` for the session index,
    `:runners` for the runner catalogue.
  - `value` — payload:
    - `:kind` — `:snapshot` replaces the reader's rows with `field`; `:delta`
      merges `field` through `combine-rows` and then drops tombstones, because a
      folded reader state is a snapshot by definition.

  Returns: the reader's new rows map."
  [rows field value]
  (rows/ingest rows field value))

;; ---------------------------------------------------------------------------
;; One Thread's history, as a reader receives it.
;; See `com.zihao.agent-session-state.history`.

(def history-detail-levels
  "Every detail level `project-history` accepts, narrowest first."
  [:summary :transcript :full])

(defn project-history
  "One Thread's stored state as the bounded payload a reader receives.

  Parameters:
  - `state` — `{:turns {turn-id {:status :user-messages :rounds}}}`, the shape
    `store/load-session` returns.
  - `options`:
    - `:since` — first Turn, or first Round in a Turn index (use the prior cursor)
    - `:detail` — one of `history-detail-levels`; defaults to `:summary`
    - `:turn` / `:round` — select a Turn's Round index or one Round's tool evidence
    - `:max-turns` / `:max-chars` — bounds, clamped by the projection
    - `:encode` / `:header` — measure the actual encoded reply, including its header

  Pages return a cursor; a single Round returns tool arguments and model-facing
  results. All modes report truncation. Pure: the caller owns IO."
  ([state] (history/project state))
  ([state options] (history/project state options)))

;; ---------------------------------------------------------------------------
;; The account's Threads, as a reader receives them.
;; See `com.zihao.agent-session-state.threads`.

(defn archive-tree
  "Index one account's unfiltered summary rows by id, counting each unarchived
   Thread and its unarchived descendants regardless of folder or expansion."
  [rows]
  (threads/archive-tree rows))

(defn thread-list
  "The account's Threads as bounded rows, newest activity first.

  Parameters:
  - `summaries` — the account's summary map, exactly `store/summaries` returns
  - `options`:
    - `:self-id` — the reading Thread; always visible, and every row reports its
      `:relation` (`self`, `parent`, `child`, `sibling`)
    - `:include-archived?` / `:include-forks?` — widen past the user's own list
    - `:max-rows` — clamped to the projection's limits

  Returns: `{:rows [...] :total n :truncated? bool}`. Pure: the caller owns IO,
  and a list never loads a runtime."
  ([summaries] (threads/thread-list summaries))
  ([summaries options] (threads/thread-list summaries options)))

;; ---------------------------------------------------------------------------
;; One reference to another Thread.
;; See `com.zihao.agent-session-state.thread-reference`.

(defn thread-reference
  "The reference one Thread's naming fields make.

  Parameters:
  - `fields` — `{:id <id> :handle <handle> :title <title>}`, each optional: a
    summary row from `store/summaries`, or the pieces a tool holds for a Thread
    it just created or resolved

  Returns: `{:thread :title :thread-id}`, or nil when nothing names a Thread."
  [fields]
  (reference/of fields))

(defn thread-reference-from-source
  "The reference a stored message's `:source` names.

  Parameters:
  - `source` — `:source` as the send edge stamped it, or `{:kind :human}`

  Returns: the reference, or nil for the account's own input."
  [source]
  (reference/from-source source))

(defn thread-source
  "The provenance a send edge stamps for one reference; the edge calls this,
  never a caller or a tool.

  Parameters:
  - `ref` — the sending Thread's own reference
  - `origin` — `{:turn :round :tool-call-id}` where the message was written, or nil

  Returns: `{:kind :agent :thread-id … :handle … :origin …}`."
  ([ref] (reference/source ref))
  ([ref origin] (reference/source ref origin)))

(defn thread-label
  "The name a reader may pass back for this Thread: its handle, or its id when the
  Thread was created before handles existed.

  Parameters:
  - `ref` — a thread reference, or nil

  Returns: a string, or nil when the reference names no Thread."
  [ref]
  (reference/label ref))

(defn thread-display
  "The pair a reader draws: the handle and title, never the id.

  Parameters:
  - `ref` — a thread reference, or nil

  Returns: `{:thread handle :title title}`, or nil; either value may be nil."
  [ref]
  (reference/display ref))

(defn thread-chip
  "The pair a chip draws, named by its live title when the reader holds the Thread.

  Parameters:
  - `ref` — a thread reference
  - `live` — the Thread as this reader sees it (`{:title …}`), or nil

  Returns: `{:thread handle :title title}`, or nil when there is no handle to open."
  [ref live]
  (reference/chip ref live))
