(ns com.zihao.agent-graph.interface
  "Account graph operations shared by extraction, storage and the browser API."
  (:require [com.zihao.agent-graph.coverage :as coverage]
            [com.zihao.agent-graph.fold :as fold]
            [com.zihao.agent-graph.merge :as merge]
            [com.zihao.agent-graph.prober :as prober]
            [com.zihao.agent-graph.schema :as schema]
            [com.zihao.agent-graph.snapshot :as snap]
            [com.zihao.agent-graph.store :as store]
            [com.zihao.agent-graph.wire :as wire]))

;; The extraction contract: three entities, their vocabularies and their reads.
(def source-kinds
  "Sources an extraction can read: `#{:chat}` until notes import exists."
  schema/source-kinds)

(def extraction-statuses
  "Every status a run holds, live or terminal."
  schema/extraction-statuses)

(def terminal-statuses
  "The statuses a finished run holds; a retry starts a new run."
  schema/terminal-statuses)

(def extraction-phases
  "Where a live run is."
  schema/extraction-phases)

(def coverage-states
  "How much of one source is in the graph: `:pending`, `:partial`, `:complete`."
  schema/coverage-states)

(def refusal-codes
  "What a run can end on without being an infrastructure fault."
  schema/refusal-codes)

(def source-schema
  "Malli schema of `source`: `{:kind :id :label}`."
  schema/source)

(def batch-position-schema
  "Malli schema of a 1-based batch position: `{:index :of}`."
  schema/batch-position)

(def coverage-schema
  "Malli schema of `coverage`: counts for one source and its next batch."
  schema/coverage)

(def stage-schema
  "Malli schema of one model stage: `{:model :steps}`."
  schema/stage)

(def extraction-schema
  "Malli schema of `extraction`: one run of one source, live or finished."
  schema/extraction)

(def refusal-schema
  "Malli schema of a refusal: `{:code :message [:status]}`."
  schema/refusal)

(defn terminal?
  "True when `extraction` is finished, whatever its outcome."
  [extraction]
  (schema/terminal? extraction))

(defn live?
  "True when `extraction` is still running."
  [extraction]
  (schema/live? extraction))

(defn elapsed-ms
  "How long `extraction` has taken: up to its end for a finished run, up to
  `now-ms` for a live one, and never negative."
  [extraction now-ms]
  (schema/elapsed-ms extraction now-ms))

(defn valid?
  "Does `value` conform to `malli-schema` — the shared read over these entities."
  [malli-schema value]
  (schema/valid? malli-schema value))

;; Portable v1 transcription.
(defn decode-document
  "Decodes one non-JSONL family file's text into EDN.

  Parameters:
  - `text` — JSON source index or version stamp.

  Returns: EDN value with every known v1 field name as a kebab-case keyword;
  keys that are data (source ids, node ids) are left as they are.

  Throws the JSON reader's error for malformed text."
  [text]
  (wire/decode-document text))

(defn encode-document
  "Encodes one EDN family document as account v1 JSON text.

  Parameters:
  - `value` — EDN value whose map keys are v1 fields or data keys.

  Returns: JSON text using the v1 camelCase field spelling; unknown string keys
  are written verbatim.

  Throws `ex-info` with `:code :unknown_graph_field` when a keyword key has no
  v1 spelling — that is refused rather than silently renamed."
  [value]
  (wire/encode-document value))

(defn decode-line
  "Decodes one JSONL line of a graph family file.

  Parameters:
  - `line` — one JSON object's text.

  Returns: the line as EDN with v1 fields as kebab-case keywords.

  Throws the JSON reader's error for malformed text."
  [line]
  (wire/decode-line line))

(defn encode-line
  "Encodes one assertion as one JSONL line.

  Parameters:
  - `line` — EDN map for one node, chain, coverage entry or checkpoint.

  Returns: one JSON object's text, without the trailing newline.

  Throws `ex-info` with `:code :unknown_graph_field` for a keyword key with no
  v1 spelling."
  [line]
  (wire/encode-line line))

(defn decode-lines
  "Decodes a whole JSONL family file.

  Parameters:
  - `text` — the file's text; blank content decodes to no lines.

  Returns: vector of decoded maps in file order. Blank lines carry no assertion
  and are skipped."
  [text]
  (wire/decode-lines text))

(defn encode-lines
  "Encodes a whole JSONL family file.

  Parameters:
  - `lines` — sequence of EDN assertion maps.

  Returns: the file's text: one JSON object per line plus a trailing newline,
  preserving `lines` order."
  [lines]
  (wire/encode-lines lines))

(defn format-version
  "Reads the declared graph-family version from `format.json`'s text.

  Parameters:
  - `text` — the stamp file's text, or nil when the file is absent.

  Returns: the version integer. A missing, blank, unreadable or non-integer
  stamp reads as 1: a corrupt stamp must never block a
  folder that is otherwise v1."
  [text]
  (wire/format-version text))

(defn assert-format!
  "Reads the format version and refuses a folder written by a newer format.

  Parameters:
  - `text` — the stamp file's text, or nil.

  Returns: the format version (1 for a missing or unreadable stamp).

  Throws `ex-info` with `:code :graph_format_newer` and `:version` when the
  stamp declares a version above 1."
  [text]
  (wire/assert-format! text))

;; Deterministic fold, chain identity and simplification.
(defn chain-key
  "Builds a derivation's identity string.

  Parameters:
  - `premises` — premise node ids; their order is ignored.
  - `conclusion` — conclusion node id.

  Returns: `\"p1+p2>conclusion\"` with premises sorted, so the same derivation
  asserted from another source merges instead of duplicating."
  [premises conclusion]
  (fold/chain-key premises conclusion))

(defn same-point?
  "Tests whether two provenance points name the same source message.

  Parameters:
  - `a` — provenance point `{:chat-id ... :message-id ...}`.
  - `b` — provenance point to compare.

  Returns: true when both `:chat-id` and `:message-id` are equal, so identity is
  the source pair and not the map's other keys."
  [a b]
  (fold/same-point? a b))

(defn unique-strings
  "Keeps distinct non-nil values in first-seen order.

  Parameters:
  - `values` — sequence of anything; nils are dropped.

  Returns: vector of the distinct values in input order."
  [values]
  (fold/unique-strings values))

(defn unique-points
  "Keeps distinct provenance points in first-seen order.

  Parameters:
  - `points` — sequence of `{:chat-id :message-id}` maps.

  Returns: vector of points, deduplicated by `same-point?`, in input order."
  [points]
  (fold/unique-points points))

(defn fold-lines
  "Folds node and chain assertion lines into current graph data.

  The first definition of a node id wins and a later line's statement becomes an
  alias of it; repeated chain assertions union their provenance. Input maps are
  never mutated.

  Parameters:
  - `nodes` — node assertion lines, in append order.
  - `chains` — chain assertion lines, in append order.

  Returns: `{:nodes [...] :chains [...]}` with one entry per node id and per
  chain key, in first-appearance order."
  [nodes chains]
  (fold/fold-lines nodes chains))

(defn simplify-chains
  "Keep independent arguments in input order."
  [chains]
  (fold/simplify-chains chains))

;; Teacher-prose coverage and the deterministic merge.
(defn prose
  "Extracts the visible prose of one assistant message.

  Parameters:
  - `content` — the message's content blocks (maps with `:text`, or strings).

  Returns: vector of non-blank prose strings in block order. A leading
  `<think>` preamble is stripped because the learner never read it."
  [content]
  (coverage/prose content))

(defn message-slot
  "Builds one message's coverage slot.

  Parameters:
  - `message-id` — id of the assistant message.
  - `content` — the message's content blocks.

  Returns a slot with message id, visible lines, revision fingerprint and token estimate."
  [message-id content]
  (coverage/message-slot message-id content))

(defn coverage-batch
  "Groups coverage slots into extraction batches.

  Parameters:
  - `slots` — coverage slots, oldest first.
  - `budget` — optional premise-token budget per batch; defaults to 4096.

  Returns: vector of batches, each a vector of slots within the budget; a single
  message is never split across batches."
  ([slots] (coverage/batch slots))
  ([slots budget] (coverage/batch slots budget)))

(defn coverage-of
  "Compares coverage slots against the entries already stored for a source.

  Parameters:
  - `slots` — coverage slots to consider.
  - `entries` — stored entries carrying `:fp`, as written by `coverage-entries`.

  Returns: `{:slots :uncovered :covered-count :covered-tokens :uncovered-count
  :uncovered-tokens}`, where `:uncovered` holds the slots whose fingerprint is
  not stored yet."
  [slots entries]
  (coverage/coverage slots entries))

(defn coverage-entries
  "Builds the coverage lines that record slots as folded.

  Parameters:
  - `source-id` — chat source the slots came from.
  - `slots` — covered slots.
  - `folded-at` — timestamp to stamp on every entry.

  Returns: vector of `{:chat-id :fp :tokens :folded-at}` maps, one per slot."
  [source-id slots folded-at]
  (coverage/entries source-id slots folded-at))

(defn merge-plan
  "Plans everything one source's merge would write, without writing it.

  Pure: the store owns every byte, so the merge rules can be proved without a
  filesystem.

  Parameters:
  - `graph` — current folded data `{:nodes :chains}`.
  - `options` — merge inputs:
    - `:source-id` — chat source being merged.
    - `:findings` — extraction findings map with `:propositions` and `:chains`.
    - `:verdicts` — map of extracted proposition id to the stored node id the
      Auditor matched; a link to an unknown node falls back to creating one.
    - `:coverage` — coverage entries to append for this run.
    - `:folded-at` — timestamp for the session checkpoint.
    - `:notes?` — true when the source is a notes source, which appends a
      checkpoint instead of coverage entries.
    - `:now` — creation timestamp for new lines.
    - `:new-id` — function of a prefix (`\"n_\"` / `\"arg_\"`) returning a fresh
      line id, so randomness stays with the caller.

  Returns new assertions, coverage or a checkpoint, and merge statistics."
  [graph options]
  (merge/plan graph options))

(defn merge-findings!
  "Applies one source's extraction findings to the account graph folder.

  Reads, plans and writes under the store's single gate, so two extractors
  cannot interleave a merge. The format stamp is created here on first use.

  Parameters:
  - `store` — store handle from `open-store`.
  - `user-id` — account id whose folder is written.
  - `source-id` — chat source being merged.
  - `findings` — extraction findings map (`:propositions`, `:chains`).
  - `verdicts` — map of extracted proposition id to matched stored node id.
  - `options` — remaining `merge-plan` inputs: `:coverage`, `:folded-at`,
    `:notes?`, `:now`, `:new-id`.

  Returns: the merge stats `{:nodes :chains :dropped-chains}`.

  Throws `ex-info` with `:code :graph_format_newer` when the folder was written
  by a newer format, and `:code :invalid_user_id` for an unusable account id."
  [store user-id source-id findings verdicts options]
  (store/merge-findings! store user-id source-id findings verdicts options))

;; The browser read model.
(defn snapshot
  "Builds the browser read model of one account graph.

  Stored chains remain the truth; an implication node is disposable
  presentation for a derivation with more than one premise. Nothing is written
  back and no layout positions are produced.

  Parameters:
  - `graph` — current folded data `{:nodes :chains}`.
  - `labels` — what the graph itself does not know:
    - `:thread-labels` — map of chat source id to thread title.
    - `:sources` — the account's source records, whose `:file-path` names a
      notes source.

  Returns: snapshot map with `:nodes` (propositions plus implication nodes),
  `:propositions`, `:edges`, `:logical-edges`, `:imp-links`, `:chains`,
  `:clusters`, and the id-keyed `:sessions`, `:file-sources`, `:node-sessions`
  maps. Only live derivations (every endpoint an existing node) participate."
  [graph labels]
  (snap/model graph labels))

(defn snapshot-wire
  "Renders a snapshot as the Agent HTTP API's JSON body value.

  Parameters:
  - `snapshot` — snapshot map from `snapshot`.

  Returns: the snapshot with snake_case keys throughout, except the id-keyed
  `sessions`, `file-sources` and `node-sessions` maps, which keep their data
  keys."
  [snapshot]
  (snap/wire snapshot))

(defn chain-statement
  "Renders one derivation as one readable line.

  Parameters:
  - `chain` — chain map with `:premises` and `:conclusion`.
  - `names` — map of node id to display name; an unknown id falls back to the id.

  Returns: premise names sorted and joined with `\", \"`, then `\" → \"` and the
  conclusion name; `\"<conclusion> (no premises)\"` when there are no premises."
  [chain names]
  (snap/chain-statement chain names))

;; The account folder.
(defn open-store
  "Opens a store over the directory that holds every account's graph folder.

  Parameters:
  - `root` — directory (File, string or Path) the caller owns; nothing above it
    is ever created by this brick.

  Returns: one handle to share between all readers and writers of this root.

  Throws `ex-info` with `:code :invalid_store_root` when `root` is not a
  directory reference."
  [root]
  (store/service root))

(defn graph-directory
  "Resolves one account's `graph` folder path.

  Parameters:
  - `store` — store handle from `open-store`.
  - `user-id` — plain account id; the folder name is the id.

  Returns: the `File` for `<root>/<user-id>/graph`. Reading the path has no side
  effect.

  Throws `ex-info` with `:code :invalid_user_id` when the id is not
  `[A-Za-z0-9_-]+`, so an id from HTTP identity cannot escape the root."
  [store user-id]
  (store/graph-directory store user-id))

(defn ensure-format!
  "Returns the graph folder's format version, creating and stamping v1 on first use.

  Parameters:
  - `store` — store handle from `open-store`.
  - `user-id` — account id.

  Returns: the version integer. An existing stamp is never rewritten, so a
  folder keeps its existing stamp.

  Throws `ex-info` with `:code :graph_format_newer` for a newer stamp."
  [store user-id]
  (store/ensure-format! store user-id))

(defn revision
  "Opaque account graph version. A reopened store starts a fresh generation."
  [store user-id]
  (store/revision store user-id))

(defn snapshot-input
  "Read graph data, sources and revision under the same gate as a merge."
  [store user-id]
  (store/snapshot-input store user-id))

(defn graph-data
  "Folds the account folder into current graph data.

  Parameters:
  - `store` — store handle from `open-store`.
  - `user-id` — account id.

  Returns: `{:nodes [...] :chains [...]}` — repeated node ids resolved and
  repeated derivations merged.

  Throws `ex-info` with `:code :graph_format_newer` when the folder was stamped
  by a newer format; the fold would silently misread assertions it cannot
  understand."
  [store user-id]
  (if-let [read-data (:graph-data store)] (read-data user-id) (store/data store user-id)))

(defn birth-proposition-names [graph source-id]
  (prober/propositions (:nodes graph) source-id))

(defn birth-sessions [graph chats sources]
  (prober/sessions (:nodes graph) chats sources))

(defn nodes
  "Reads every node assertion of one account.

  Parameters:
  - `store` — store handle from `open-store`.
  - `user-id` — account id.

  Returns: vector of node lines in append order; repeated ids are not resolved
  here (`graph-data` folds them)."
  [store user-id]
  (store/nodes store user-id))

(defn chains
  "Reads every chain assertion of one account.

  Parameters:
  - `store` — store handle from `open-store`.
  - `user-id` — account id.

  Returns: vector of chain lines in append order."
  [store user-id]
  (store/chains store user-id))

(defn coverage
  "Reads the account's coverage entries.

  Parameters:
  - `store` — store handle from `open-store`.
  - `user-id` — account id.

  Returns: vector of `{:chat-id :fp :tokens :folded-at}` entries recording which
  source messages the graph already folded."
  [store user-id]
  (store/coverage store user-id))

(defn session-checkpoints
  "Reads the account's session checkpoints.

  Parameters:
  - `store` — store handle from `open-store`.
  - `user-id` — account id.

  Returns: vector of checkpoint lines from `sessions.jsonl`."
  [store user-id]
  (store/session-checkpoints store user-id))

(defn sources
  "Reads the account's source records.

  Parameters:
  - `store` — store handle from `open-store`.
  - `user-id` — account id.

  Returns: map of source id to source record; `{}` when `sources.json` is
  absent."
  [store user-id]
  (if-let [read-sources (:read-sources store)] (read-sources user-id) (store/sources store user-id)))

(defn append-node!
  "Appends one node assertion to the account folder.

  Parameters:
  - `store` — store handle from `open-store`.
  - `user-id` — account id.
  - `node` — node line to write.

  Returns: the written `node`.

  Throws `ex-info` with `:code :unknown_graph_field` for a keyword key with no
  v1 spelling."
  [store user-id node]
  (store/append-node! store user-id node))

(defn append-chain!
  "Appends one chain assertion to the account folder.

  Parameters:
  - `store` — store handle from `open-store`.
  - `user-id` — account id.
  - `chain` — chain line to write.

  Returns: the written `chain`.

  Throws `ex-info` with `:code :unknown_graph_field` for a keyword key with no
  v1 spelling."
  [store user-id chain]
  (store/append-chain! store user-id chain))

(defn append-coverage!
  "Appends one coverage entry to the account folder.

  Parameters:
  - `store` — store handle from `open-store`.
  - `user-id` — account id.
  - `entry` — coverage entry `{:chat-id :fp :tokens :folded-at}`.

  Returns: the written `entry`."
  [store user-id entry]
  (store/append-coverage! store user-id entry))

(defn append-session-checkpoint!
  "Appends one session checkpoint to the account folder.

  Parameters:
  - `store` — store handle from `open-store`.
  - `user-id` — account id.
  - `checkpoint` — checkpoint line `{:chat-id :folded-at}`.

  Returns: the written `checkpoint`."
  [store user-id checkpoint]
  (store/append-session-checkpoint! store user-id checkpoint))

(defn write-sources!
  "Replaces `sources.json` with the given document.

  Parameters:
  - `store` — store handle from `open-store`.
  - `user-id` — account id.
  - `document` — map of source id to source record.

  Returns: the written `document`. The replacement is atomic."
  [store user-id document]
  (store/write-sources! store user-id document))

(defn upsert-source!
  "Inserts or replaces one source record, leaving every other source untouched.

  Parameters:
  - `store` — store handle from `open-store`.
  - `user-id` — account id.
  - `source` — source record with a non-blank string `:id`.

  Returns: the written `source`.

  Throws `ex-info` with `:code :invalid_source` when `source` is not a map or
  carries no usable `:id`."
  [store user-id source]
  (store/upsert-source! store user-id source))
