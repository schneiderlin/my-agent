# Missionary agent sessions

The shared agent stack powers the My Agent backend. See the
[brick layout](../../docs/decisions/missionary-brick-layout.md) for ownership.

## Where this code lives now

The prose below was written when the backend was one flat directory. The code is
now split into Polylith bricks; the original module names still appear as
prose shorthand.

| Prose name | Brick / project | Namespace |
| --- | --- | --- |
| `baml_relay.clj`, `baml_agent.clj`, `model_request_server.clj`, `model_provider/` | `components/agent-model` | `com.zihao.agent-model.*` |
| `snapshot_delta.cljc` | `components/agent-flow` | `com.zihao.agent-flow.*` |
| `flow_transport.clj`, `interface/browser.cljs` | `components/flow-transport` | `com.zihao.flow-transport.interface`, `com.zihao.flow-transport.interface.browser` |
| `net/` | `components/agent-net` | `com.zihao.agent-net.*` |
| `session/` (`loop`, `store`, `registry`, `compaction`, `message`, `turn_event`) | `components/agent-session` | `com.zihao.agent-session.*` |
| `session/state.cljc`, `model_request.cljc` | `components/agent-session-state` | `com.zihao.agent-session-state.*` |
| `session_index/` | `components/agent-session-index` | `com.zihao.agent-session-index.*` |
| `runner/wire.clj`, `result.clj`, `connection.clj`, `execution/core.cljc` | `components/agent-runner-wire` | `com.zihao.agent-runner-wire.*` |
| `runner/server.clj`, `registry.clj`, `catalogue/`, `delivery/` | `components/agent-runner-server` | `com.zihao.agent-runner-server.*` |
| `runner/client.clj`, `execution/store.clj` | `components/agent-runner-execution` | `com.zihao.agent-runner-execution.*` |
| `product/` | `bases/my-agent-missionary` | `com.zihao.my-agent-missionary.*` |
| `account/` | `components/agent-account` | `com.zihao.agent-account.*` |
| `sqlite/writer.clj` | `components/agent-sqlite` | `com.zihao.agent-sqlite.*` |

The deployable backend is `projects/my-agent-missionary`. Brick owners are
listed in each brick's `decision-map.md`.

## The nodes

- `baml_relay.clj`: the generated Java `relay_invoke_stream_async` is wrapped
  as a cold Missionary task. Ordered callbacks become Clojure event maps; the
  task returns the authoritative final result, including tool calls in
  `:turn-json`. Cancellation targets the original Java future and engine call.
- `model_request_server.clj`: a model request owns `m/store → m/signal` and a
  keep-reading reduction. Text and thinking concatenate, complete tool calls
  merge by id, and metadata uses the latest supplied value. Keep-reading
  drives the signal even with zero clients.
  Cancelling a client never cancels the model request. No argument retains the
  manual append demo; a generated `RelayRequest` starts BAML.
- `model-request-server/flow-for`: per-subscription transfer adapter. First transfer
  returns a complete `:snapshot`; subsequent transfers return `:delta`.
  A pending local write leaves the next aggregate in signal.
  Tagging happens on deref; `m/eduction` here would prefetch an extra delta.
- `flow_transport.clj`: serial Missionary task per socket, owning a source
  iterator per slot. Notifications, incoming packets and asynchronous write
  callbacks enter one event queue. Only a completed local write permits the next
  ready source transfer. Unsubscribe still cancels upstream while a write is busy.
- `interface/browser.cljs`: cold browser discrete slots sharing one socket per URL.
  A subscription-operation receipt FIFO establishes each slot's epoch boundary.
  Slot cleanup surrounds the whole subscription, outside `m/ap` value forks.

## Wire contract

EDN is intentional: both endpoints are Clojure-family runtimes.
All active executions at the same URL share a connection, with explicit slot
addresses. There is no `:index`, `:pull`, or per-value credit:

```clojure
;; Client → server: one packet can change several subscriptions.
{:acks 0
 :ops [{:op :subscribe :slot 0
        :key [[:session "local-demo"] :model/request {:request-id :demo}]}
       {:op :subscribe :slot 1
        :key [[:session "local-demo"] :agent/session {:session-id "example"}]}]}

;; Server → client: receipt for ONE client packet plus both initial values.
{:acks 1
 :values {0 {:kind :snapshot :request-id "..." :revision 2 :text "AB"}
          1 {:kind :snapshot :status :waiting :turns {}}}
 :ends #{} :errors {}}

;; After the LOCAL asynchronous write completes, another ready value may send.
;; No client response is needed to permit this packet.
{:acks 0 :values {0 {:kind :delta :request-id "..." :revision 5 :text "CDE"}}
 :ends #{} :errors {}}

;; Client piggybacks receipt of two server packets on an unsubscribe.
{:acks 2 :ops [{:op :unsubscribe :slot 0}]}

;; Or sends a pure ACK when there is no subscription operation to carry it.
{:acks 2 :ops []}

;; Slot-local terminals follow the slot's values; other slots keep running.
{:acks 0 :values {} :ends #{1} :errors {}}
{:acks 0 :values {} :ends #{} :errors {1 "upstream failed"}}
```

The server drains currently queued events, then samples each ready slot once
into one packet if the writer is free. At most one local asynchronous write is
pending **per connection**. Readiness callbacks carry identity, never payloads;
the value stays in its source until this sampling point. A discrete source is
not read again until the next local write completes. Signals aggregate pending
deltas and `m/watch` may coalesce snapshots. We do not apply generic last-write-
wins to append deltas or discrete values. This is a batching boundary, not a
claim of Electric's graph-wide glitch freedom: independent publishers are not
one transaction, and bridge events still commit through their own rf2 epochs.

ACKs count **packets in the opposite direction**, excluding pure ACKs. Client
packets with operations and server packets with values/ends/errors each count
once, regardless of the number of slots. Incoming ACKs are processed before
values in the same packet. The browser schedules outgoing operations and ACKs
in a microtask, piggybacking when possible and otherwise sending a pure ACK;
the server includes its pending ACK count in its next local write. Pure ACKs
neither enter the receipt FIFO nor generate another ACK.

The browser's FIFO retains only each outgoing packet's subscription operations
and local execution tokens, never value payloads. A peer ACK pops that many
oldest tickets. The server is producer-only, so its tickets contain no lifecycle
operations and reduce to an unacknowledged packet count.

Release retires the local slot epoch immediately and queues unsubscribe; remote
cancellation occurs when the server processes it. A quick reacquire can reuse
that retired slot, but gets a new local token. Its values/terminals are discarded
until the ticket containing **its own subscribe** is ACKed. Old subscribe ACKs
cannot open this new epoch. The server processes unsubscribe then subscribe in
order, cancels the old source and creates a fresh source. Thus the packet that
ACKs the new subscribe is the exact cut: its snapshot is accepted, earlier old
data is discarded. Even when both operations share one packet, they are kept
in order rather than collapsed to no change. No wire generation or sequence
number is needed. The final retired slot is removed on unsubscribe ACK; an empty
connection then closes. Other slots remain live throughout.

TCP/WebSocket supplies connection ordering. Socket loss or local write failure
fails every live slot on that connection; no replay, retry or exactly-once
continuation across reconnects. Release/reacquire for a new snapshot. Thinking
trusts flow ordering: snapshot replaces, delta appends without business sequence
checks.

Moving the gate from peer reads to local writes deliberately removes end-to-end
read backpressure. A slow network can delay local write completion and leave
aggregation in the signal, but slow JS/consumers may accumulate browser messages
and per-slot mailbox values without bound. ACKs acknowledge protocol receipt,
not consumption, render, or business commit. There is no bounded prefetch window
or enabled `bufferedAmount` throttle. The adapter remains a discrete flow, not a
transparent implementation of arbitrary `m/cp` sampling.

## Design evidence

Late diffs are harmful when an old chain reaches a newly acquired epoch.
This experiment immediately detaches a retired consumer, so it need not maintain
Electric's unread old session, but must preserve that new-epoch boundary.

Checked against Electric commit `bf40b503827894acfed527281299a3337ec7b16a`:
`runtime3.cljc`'s `socket-message` handles ACKs before input diffs,
`socket-unacked-push/pull` retain operation receipts, and `socket-transfer`
batches output. `electric_ring_adapter3.clj`'s `write-msgs` waits for the local
`ws/send` callback. We borrow these contracts, not the eight-state session
machine, incseq scripts, XOR demand encoding, or owner-thread/CAS machinery.

## BAML Java → Missionary

`build-baml.sh` uses the sibling BAML fork (override with
`SYNAPSE_BAML_FORK_ROOT`), builds CLI and Java native bridge from the same
revision, copies the current relay sources into a disposable project, generates
the typed Java SDK, and compiles it with the bridge. Everything generated lives
in ignored `.runtime/baml-relay/`. Rebuild after changing relay/toolchain sources.
Java 17+, Cargo, and the repo's `bin/baml` toolchain are required. This prototype
packages the native library for Linux x86_64. The first Rust build can take
several minutes; ordinary tests do not rebuild Rust or Java.

From `projects/my-agent-missionary/`, start `clojure -M:baml` and evaluate:

```clojure
(require '[baml-relay :as relay] '[model-request-server :as models])
(def request
  (models/model-request!
    (relay/fixture-request {:text "Answer: 42" :thinking "Check 6 × 7"
                           :chunk-size 2})))

;; Reading the result does not start another model request.
((:result request) prn prn)

;; Any number of clients may subscribe independently.
(def ready (promise))
(def client ((models/flow-for request) #(deliver ready true) #(println :end)))
@ready
@client                         ; full snapshot, then pending aggregate deltas
(client)                        ; unsubscribe this client only
((:cancel! request))            ; cancel BAML and keep-reading, even with clients
```

`relay/invoke-task` accepts a generated `baml_sdk.RelayRequest`, so custom and
built-in models use the same wrapper as Fixture. The fixture helper only makes
offline examples convenient; it does not replace the BAML engine with a mock.
Its event kinds are `:text-delta`, `:reasoning-delta`, `:tool-use-done`, `:usage`,
`:done`, `:error`. Complete calls have `{:id ... :name ... :args {"key" ...}}`;
nested Java argument maps/lists become Clojure maps/vectors for EDN transport.
The aggregate strips `:kind`; `models/flow-for` adds `:snapshot` or `:delta`
at transfer time. Aggregation retains strings and a `:tool-calls` map keyed by
call id, not an event list. It does not execute tools or stream partial arguments;
an agent layer must use the authoritative final result to execute calls.

Normal completion is `:status :completed` plus `:result`; model errors return
`{:ok? false ...}` and produce `:status :failed`. Java/engine exceptions fail
the result task. `Done` alone does not finish it. Cancelling the model publishes
`:cancelled` and fails its result task with `missionary.Cancelled`. The read-model
signal retains terminal data for later subscribers; model completion does not
close this long-lived resource flow. Explicit cancel freezes the source with
its final aggregate, terminates subscribers, and stops keep-reading. There is
no new business revision/gap validation.

Jetty exposes a real BAML Fixture under
`[[:session "local-demo"] :model/request {:request-id :fixture}]` on `/flow`.
The existing visible panels still use `:demo` for manual append experiments.
The same rf2 bridge accepts both, preserving `:thinking`, `:tool-calls`, `:status`,
`:usage` and `:result` in entry data while combining deltas. This local
prototype carries full result/error data; a production public read model needs
its own projection of internal diagnostics and tool data.

## Server agent loop

The experiment uses these names:

- **Round**: one LLM call, including its streamed events and final result.
- **Turn**: one batch of user messages followed by rounds and tool executions until a
  normally completed round has no more tool calls and supplies the final answer.
- **Agent loop**: multiple turns sharing a journal, waiting for user input
  between turns.

`session/` owns runtime lookup, execution storage and shared state.
The host uses `session.interface/service(path, options-for, options)`, which returns
`:create!`, `:session-for!`, `:cancel-turn!`, `:retry-round!`, `:fork!`,
`:index-signal-for`, `:rename!`, `:archive!`, `:delete!`
and `:shutdown!`. Creation takes `[id metadata]` with an explicit `:user-id`;
the demo seeds `fixture-user`/`fixture-agent`. Startup proactively loads unfinished
turns, accepted pending inputs and graceful stops through the same registry.
Idle sessions remain lazy; creation only seeds storage. `options-for(session-id,
context)` supplies model and tool tasks; context contains runner/workdir and
creation's fixed `:config` when present. Fork inherits this configuration.
With `{:runners runners}` the service
owns durable delivery and the host supplies `:server-tools` instead of a tool
adapter. Tool tasks receive `[{:turn n :round n} call]`. A returned
runtime exposes `:signal`, `:submit!`, `:stop!`, `:cancel-turn!`, `:retry-round!`,
`:cancel!`, `:shutdown!`, `:result`.
`session/state.cljc` is the shared public snapshot/delta reducer for observers.
Internal `session/loop.clj` owns `turn-task`, `agent-loop-task`, and `start!`.
`baml_agent.clj` supplies `round-task` using the generated Java relay SDK,
converts the journal into typed BAML events, and takes complete tool calls from
the final result. Its comment section has a two-round-per-turn Fixture example.
The existing model-request server is the earlier standalone round experiment;
the agent calls the cold relay task directly, so cancellation propagates through
`m/?` to the active Java call instead of merely cancelling a result observer.
Native callbacks preserve the caller's dynamic bindings and Clojure loader,
including when a continuation first initializes a tool coroutine class.

`start!` returns:

```clojure
{:signal  ... ; first transfer: snapshot; later transfers: sparse deltas
 :submit! ... ; (submit! text) returns a task: completes when input is accepted
 :stop!   ... ; (stop!) returns a task: graceful stop between turns
 :cancel! ... ; cancel reasoning/tool observation; issued remote work still settles
 :result  ...} ; task observing the loop's final journal or failure
```

The loop publishes sparse updates into `m/store → m/signal`, using the same
associative `session.state/combine` at both nodes. Keep-reading holds the signal
alive independently of external observers, and terminates when the loop closes
the store. The shared `snapshot-delta/flow` adapter tags values on transfer:
each observer's first read contains the complete history/current state; later
reads contain only updates since that observer's previous read. Late observers
can see several previous turns plus the in-flight round in their first snapshot.

Turn and round maps are keyed by zero-based index, and tool maps by call id.
Pending text/thinking updates append only within the same round; metadata takes
the latest value. Slow observers receive combined updates, not an event list.
Fast observers can read individual text/thinking deltas; no guarantee is made
that an empty round or every intermediate status is observed separately.
`session.state/ingest` replaces state on snapshot and combines subsequent deltas.

### Interruption at the round/tool boundary

One batch is an LLM round followed by **all** tool calls from its final result.
New input does not cancel this batch, even if it arrives during the model call
or the first of several serial tools. The signal publishes
`:pending-inputs [{:text ...} ...]` after the synchronous input commit. When the
batch finishes, the old turn becomes `:interrupted`, its next round is skipped,
and **all messages then queued** start one new turn at round 0. The messages
remain separate ordered user entries, rather than concatenated text. The journal
keeps the full assistant call batch and every tool result before these entries. A round that
already produced a final answer with no tools completes its old turn normally.

`m/join` owns execution and a separate inbox receiver concurrently. The receiver
serializes input admission and boundary requests while execution awaits a model
or tool. At a batch boundary execution checks for queued input, then requests
the next turn's journal. The receiver moves the entire current queue into that
journal and clears the queue in **one SQLite transaction**, before the next model
starts. Messages accepted after this transfer wait for the following boundary.
Model failure pauses the Turn. Execution failure closes just that Turn unless
the runtime can no longer trust its checkpoint (for example a failed commit).
Whole-loop cancellation cancels both branches.

The inbox holds up to 100 accepted messages, excluding the active turn. Overflow
fails immediately with `:pending_queue_full`, without writing or changing state;
it does not wait for model progress. Acceptance order determines journal order.
`:stop!` closes admission, lets the current turn reach its final answer, then
processes already accepted messages before stopping. Its intent is durable too.
HTTP 202 means the accepted input is committed to SQLite, not that its turn has
finished. There is no user-input request deduplication.

```clojure
;; First read just after startup (a later subscription includes existing turns).
{:kind :snapshot :status :waiting :pending-inputs [] :turns {}}

;; Round creation can be observed with empty content.
{:kind :delta :status :running
 :pending-inputs []
 :turns {0 {:user-messages [{:text "Read the file" :source {:kind :human}}] :status :running
            :rounds {0 {:status :running :text "" :thinking ""
                        :tool-calls {} :tools {}}}}}}

;; Later reads include only changed fields at their turn/round identity.
{:kind :delta :turns {0 {:rounds {0 {:thinking "Check the file"}}}}}
{:kind :delta :turns {0 {:rounds {0 {:text "The answer is "}}}}}
{:kind :delta :turns {0 {:rounds {0 {:text "42"}}}}}
```

Input commands still use unbuffered `m/rdv`. A send task may briefly await the
receiver's current transaction, but not an entire model/tool batch. The bounded
queue belongs to the receiver, not to the rendezvous. Cancelling a sender before
reception withdraws it; cancellation after reception cannot undo a committed input.
Cancelling an observer does not stop execution. Cancelling the loop fails pending
sends and its result task, and leaves a final observable cancelled state.
Tools execute serially and return text in this slice. Model errors, refusal and
token truncation pause the Turn; ordinary tool errors are outputs for the model.
There is no automatic retry of recorded failures or parallel tool execution.

### Persistence and recovery

`session/store.clj` uses four execution tables in SQLite WAL mode with
`synchronous=FULL`:

| Table | Identity | Durable data |
| --- | --- | --- |
| `sessions` | session id | User ownership, fixed binding/existing metadata, pending vector and loop control/cursors |
| `turns` | session + turn | Ordered user messages, status and structured cancellation |
| `rounds` | session + turn + round | Complete model result, status/error |
| `tool_results` | session + turn + round + tool id | One actual tool output |

Complex payloads remain EDN; content blocks stay inside the model result.
`session_summaries`, `deleted_sessions`, delivery and catalogue remain separate.
`session/registry.clj` owns an atom of `id -> delay`.
HTTP messages and resource subscriptions share the same lookup. The winning
delay loads persistence hooks and starts the runtime once; concurrent lookups
for that id await the same result. Other ids can initialize independently.
The `swap!` function only installs a delay, with no I/O or runtime startup.
Existing database sessions load on demand; lookup never creates a missing id.
The server still seeds the fixture record at startup for the demo.

Loaded sessions, missing results and initialization exceptions remain cached
until server restart, explicit creation clears a missing lookup, and hard delete
shuts down/evicts its runtime. There is no automatic load retry, lease, or
observer-dependent execution. This registry guarantees one runtime per id
within this server JVM; this prototype has no cross-process ownership/fencing.

`agent/start!` optionally accepts `:persistence (storage/session db id)`. Without
it the original in-memory execution remains available. The persistence adapter
supplies the initial snapshot, resume data and a synchronous commit hook; the
loop still uses its round batch, turn, and cross-turn tasks.

The commit boundaries are:

- Persist accepted input (including pending input or a graceful stop) before its
  submission task succeeds. Capacity rejection does not write to the database.
- Clear queued messages and store all of them in the next turn's message vector in one
  commit, so a crash cannot drop or duplicate messages between queue and history.
- Record the active turn/round before calling the model; its journal is derived.
- Commit the complete model result before publishing round completion or calling
  any tools. Tool declarations come from that result, never streamed previews.
- Commit each tool result before publishing its completion or executing the next
  tool. Commit the turn boundary and terminal outcomes before publishing them.

These are blocking SQLite transactions, not fire-and-forget saves or queue
receipts. Session, Runner delivery/catalogue, image and preference mutations on
the shared `server.sqlite` datasource serialize their complete transactions
through one in-process writer gate. WAL reads remain concurrent. Runtime state
advances only after commit returns.
Storage failures fail the relevant task and cannot acknowledge an uncommitted
input or start downstream work. If even the terminal failure cannot be saved,
the runtime closes with an error and the database retains its last good boundary.

`load-session` assembles runtime state, journal and resume data in one read
transaction at startup or explicit load. No full journal, nested historical
state or batch is persisted. Turn/round ids order history; each complete model
result orders its tool messages. The active batch is rebuilt separately from
its input journal.

`(store/commit! db session-id event options)` writes the event's identified rows
and summary in one transaction, then notifies the index. It reads session control
and summary, plus the current turn/round by complete primary key when needed.
It never loads or compares the full historical state. Tests prepare recovery
boundaries with creation and the same event commits used by execution.

On `:loop/ended`, only the active turn and unfinished current round close.
Completed model results remain completed. Missing tool states derive from the
closed turn at load; no manufactured tool output is stored. Old history is
neither scanned nor rewritten during this transition.

Tasks, signals, rendezvous, observers, Java futures,
and cancellation functions are rebuilt, never serialized. Streaming deltas and
tool-start notifications remain transient. Historical display content is rebuilt
from complete results, so unfinished previews may disappear after restart.

Recovery resumes only at these boundaries. A process-interrupted model call runs
again from its derived journal; an explicitly failed Round stays paused.
A committed model result is reused; completed tools are
skipped and missing tool results are requested again, serially. Remote requests
reuse durable execution keys; Runner deduplication prevents reexecution.
Pending input still waits
for every tool in that batch; a saved final answer still completes its old turn.
Waiting sessions restore history and await input. Stopped and cancelled sessions
remain terminal. A failed runtime with a safe checkpoint can be replaced on the
next lookup. `:loop/recovered` advances past a closed failed Turn without running
its tools. Old failed Turns with no dispatch record project missing results as
unknown. Unsafe checkpoints reject new commands with `:session_recovery_required`.
This does not restore an arbitrary suspended
coroutine, model stream, or an internal position inside a tool.

`:shutdown!` cancels the current runtime without recording business cancellation,
allowing a later runtime to resume its checkpoint. `:cancel!` records explicit
cancellation. An abrupt process exit likewise leaves the last committed boundary.
Runner restart with accepted but unrecorded results returns an explicit failure,
never an automatic tool rerun. Local Server tools still have no durable execution
ledger. Neither path promises exactly-once external side effects.

### Independent runner connection

`runner/connection.clj` owns two discrete mailbox flows (incoming and outgoing)
under one connection task. It serializes local socket writes and waits for their
completion callbacks; receiving proceeds independently. Only the connection task
consumes these flows. Hosts use the cold `:send-task` and socket callbacks
`:receive!`/`:fail!`, rather than installing additional flow consumers.
Cancellation or connection failure closes the socket and cancels both branches.
Messages are not coalesced like UI snapshot/delta data.

`runner/server.clj` owns connection-scoped RPC attempts only. A five-second
attempt deadline makes a lost response retryable. `runner/delivery/` owns durable
dispatch intents, polling, results and ACK obligations in the session database.
Its `tool-task` adapts `[context call]`: named Server tools execute locally;
other calls use `[session-id turn round tool-id]` as the stable execution key.
`:request-id` is a fresh UUID for one RPC attempt, not an execution identity.

Before an online connection permits a durable dispatch intent, cancellation
withdraws the business wait without issuing work on reconnection. After that
commit, delivery owns recovery even if the socket write or its receipt is lost.
Losing a session observer or cancelling the session does not cancel handoff.
Cancelled sessions stay cancelled; their outstanding handoffs recover on startup
without restarting reasoning. `:shutdown!` stops the host's session runtimes and
delivery workers without changing durable business outcomes.

Result and pending-ACK state are saved atomically in a delivery row before a
session can consume the result. The row is retained even after Runner cleanup,
closing the crash window before the session checkpoint consumes it. The Server
polls once per second while pending and retries ACK until Runner confirms durable
delivery. Neither result acquisition nor ACK retry needs a Runner delivery timer.
Each handoff has its own task; an offline Runner does not block other Runners.

`runner/registry.clj` owns registration, lookup and token-checked removal of
live connections in a plain in-memory atom map. It rejects duplicate live runner
ids; it does not load from or write to the database.

The runner opens its own `/runners/<runner-id>` WebSocket, independent of `/flow`
and the browser. In this unauthenticated local experiment the URL identifies the
runner; duplicate live ids are rejected. This endpoint is not a public deployment
interface. EDN messages are:

```clojure
;; Server → Runner. Repeated execute returns state/result without rerunning.
{:op :execute :request-id "attempt-uuid" :key ["runner-fixture" 0 0 "tool-id"]
 :request {:session-id "runner-fixture" :runner-id "fixture" :workdir "."
           :call {:id "tool-id" :name "read_file" :args {"path" "src/main.clj"}}}}
{:op :poll :request-id "another-attempt" :key ["runner-fixture" 0 0 "tool-id"]}
{:op :ack :request-id "ack-attempt" :key ["runner-fixture" 0 0 "tool-id"]}

;; Runner → Server; other states: :missing, :running, :delivered, :rejected.
{:op :reply :request-id "another-attempt"
 :response {:state :completed :result {:outcome :ok :output "tool output"}}}
;; Failure result: {:outcome :error :error {:code :tool_failed :message "..."}}
```

`runner/execution/` owns one process runtime and SQLite ledger, independent of
connections. It atomically accepts a key before execution; same key with different
request data is rejected. Completed results are persisted before replies. ACK
clears result data but keeps the request/deduplication record. Process restart
turns accepted-without-result records into explicit failures, since effects may
already have occurred. There is no automatic rerun of those tools.

`runner/client.clj` connects using this execution service, with bounded reconnect
backoff; socket handlers never own tool lifetime. Its CLI uses a fixture tool that
returns fixed text after 700 ms; it does not read real files or run shell commands.

Keep one runtime per Runner ledger, paired with one Server/session identity
domain. Changing Runner/server identity requires a separate ledger path; the
experiment does not implement authenticated pairing, multi-process fencing,
ledger garbage collection, or remote tool cancellation. Results and deduplication
records are deliberately retained on the Server; Runner tombstones are unbounded.
Fatal delivery errors appear in the service's `:delivery-failures` atom; individual
startup lookup failures appear in `:recovery-errors`.

## Session index and metadata

The previous invalidation/full-refresh index is superseded by committed row
patches. `session.interface/service` wires its index to the independent SQLite
`session_summaries` table. Reads constrain the stored user id in SQL and return
all summaries, including archived rows; they never decode checkpoints or start
runtimes. The host facade is trusted server code, with no new HTTP/WS route or
authentication product. Existing demo routes remain fixture-only surfaces.

```clojure
((:create! service) "session-id"
 {:user-id "user-id" :agent-id "agent-id" :runner-id "runner-id"
  :workdir "/workspace" :parent-session-id nil})
((:index-signal-for service) "user-id") ; cold flow
((:rename! service) "user-id" "session-id" nil) ; nil clears custom title
((:archive! service) "user-id" "session-id" true)
((:delete! service) "user-id" "session-id")
```

Each row has `:id :title :created-at :activity-at :status :stopping? :agent-id
:runner-id :workdir :parent-session-id :archived? :forked?`, plus `:fork-position`
for child branches. Times are epoch milliseconds;
initial activity equals creation time. Nil title leaves default copy to the
frontend. Runner/workdir cannot change after creation; directory identity is the
runner/path pair. Archive is list organization and never blocks execution,
recovery or input and never clears automatically. Creation's existing `:config`
is persisted and passed to the task factory; no configuration directory is added.

Activity advances on accepted user input, completed model round, completed tool,
and execution terminal transition. Streaming, rename, archive and graceful-stop
request do not advance it. Status is waiting/running/paused/stopped/cancelled/failed,
plus `:stopping?`. Execution rows and summary update commit together before
notification; list organization edits write only the summary. Notifications carry
only changed fields; creation carries the whole row and delete `{id nil}`.

`session-index.interface/service(query-task)` remains the lower-level index
constructor. It returns `:signal-for(user-id)` and `:changed!(user-id, patch)`.
First subscription registers a per-user PROCESS under a short lock, then reads
storage outside it. Changes during that query buffer in order; application of
the buffer and switching to normal publication share one serial boundary.
There is no follow-up query, pagination or version mechanism.

The first transfer is `{:kind :snapshot :sessions {id row}}`; later transfers are
`:delta` envelopes containing row field patches. `session-index.state/ingest`
reconstructs client state. `m/store`/`m/signal` and the initialization filter's
`m/relieve` aggregate with one associative row operation, preserving `{id nil}`
and `{:title nil}` for slow readers without baseline diffs. Snapshots omit row
tombstones; late patches cannot revive an id deleted in the PROCESS.

Readers share one PROCESS; last release immediately removes it and cancels an
in-flight initialization query. Absent users ignore notifications. A later
subscription reads authoritative summaries afresh. Query errors propagate with
no automatic retry, and stale cleanup cannot evict replacement instances.
Execution survives losing session observers independently of index demand.

Hard delete checks durable status and pending input: waiting/stopped/cancelled/
failed without pending inputs may delete; running, paused or pending work rejects with
`:session_busy`. Explicit cancellation clears queued inputs. Failure preserves
accepted inputs; shutdown preserves recovery data. Deletion atomically erases the
summary and execution rows, then stops/evicts the runtime. The commit gate serializes
delete with submit, so either accepted input prevents deletion or deletion
prevents acceptance. Persistent deleted-id tombstones prohibit ID reuse and late
event commits. Issued Runner delivery rows survive deletion and continue
pull/result/ACK across Server restart without updating session/index state.

Demo startup provides explicit ownership metadata for its two fixture records.
One shared datasource monitor serializes all in-process Server writers;
cross-process fencing and tombstone garbage collection remain outside the
experiment.

See [Missionary session lifecycle](../../docs/decisions/missionary-session-lifecycle.md)
for the agreed ownership boundaries.

## Turn cancellation and Runner catalogue

`((:cancel-turn! service) session-id turn-id)` returns a cold task yielding the
target's terminal status. An active target is durably cancelled; pending inputs
immediately advance without waiting for issued Runner tools. Completed targets
are unchanged, and unknown targets report `:turn_not_found` or
`:session_not_found`. Committed history survives with paired explanations for
missing tool results. Late actual results remain in delivery storage, without
rewriting subsequent model history. Session-level `:cancel!` remains separate.

Turn cancellation stores a record such as
`{:round-id 0 :unresolved-tools {"a" :dispatched "b" :not-dispatched}}`.
Dispatch facts are captured at cancellation;
dispatched means unknown result and possibly still running, while not-dispatched
means unexecuted. Both live and recovered journals use the same explanation
mapping to pair missing tool messages. These synthetic explanations never enter
`tool_results`. Uncommitted previews never enter the journal, and late real
results cannot rewrite the cancellation record. Pending inputs immediately
continue in their original order without waiting for old delivery work.

### Model failure and retry (stage 3)

Model request failure commits the current Round as `:failed` with its latest
error and the Turn as `:paused`. The summary derives `:paused` in that transaction.
The loop continues accepting pending messages without consuming them. Restart
preserves explicit pauses; a process-interrupted request without a committed
failure resumes automatically. Unfinished previews never become model history.

`((:retry-round! service) session-id turn-id round-id)` returns a cold task;
the runtime equivalent takes `[turn-id round-id]`. It retries only the target
failed Round of a paused Turn, retaining its identity, original input and fixed
config. It clears the previous preview/error before requesting again. Prior
tools do not rerun; an already running retry returns its current state without
parallel dispatch. The result is `{:turn-id t :round-id r :status :running}`.
Missing identities use `:session_not_found`, `:turn_not_found`,
`:round_not_found`; completed or otherwise conflicting targets use
`:retry_conflict`. Only latest status/error/result is retained, with no attempt table.

Turn cancellation also works while paused and immediately releases retained
pending input. Graceful stop still drains work: a paused Turn waits for explicit
retry/cancel. Ordinary tool business errors become committed outputs for the
model, including an explicit unknown-outcome description for Runner
`:execution_interrupted`; they never cause reexecution. Offline delivery waits.
A rejected image becomes a tool failure after durable Runner delivery. A delivery
protocol error bypasses the model and tool error handlers. `:turn/failed` closes
the batch with `:unknown` or `:skipped` for missing calls, preserving real receipts.
SQL errors, failed commits and conflicting tool results stop execution instead.

### Service Fork (stage 4)

The trusted host calls a cold task, with ownership validated in storage:

```clojure
((:fork! service) trusted-user-id source-id
 {:turn-id 0 :round-id 1 :mode :regenerate ; or :branch
  :session-id "new-id"}) ; optional; otherwise a UUID is generated
```

The task returns the new id. Regenerate copies history before the target Round
and the Turn's full original user batch, then executes the same Round position.
It omits that Round's result, later history, pending and delivery/ACK ownership.
The execution intent commits first, so recovery also starts it after a crash
between commit and runtime startup. Initialization failures after commit appear
in `:recovery-errors`; they do not undo a successful Fork.

Branch copies through the target's complete result and actual tools, then waits
for new input. All tools must have results, or a cancelled Turn must supply
structural explanations for missing outputs. Partial running tools reject with
`:fork_incomplete_tools`, absent complete results with `:fork_incomplete_round`.
Regenerate can proceed while the source's tools run. A mid-Turn Branch ends that
copied Turn as `:interrupted`; copying a whole terminal Turn preserves its state.
Loading, subscribing and restarting never execute copied Branch Turns.

Fork copies table prefixes within one transaction and the existing write gate.
Child rows are self-contained, inherit binding/config and record
`:parent-session-id` plus `:fork-position {:turn-id t :round-id r :mode op}`.
Source execution continues independently and source deletion cannot break the
child. Cancellation facts use the same journal explanation mapping. Tool stable
keys include the new session id. No Runner connection, directory revalidation or
skills/AGENTS read is required.

Successful Fork atomically creates all child rows/summary and permanently sets
the source's independent `:forked? true` metadata/summary flag. Index consumers
may filter that flag. Child deletion never resets it; a failed transaction
publishes nothing and leaves the source flag unchanged. Children default to
`:archived? false` and `:forked? false`. Notifications follow commit; regenerate
startup follows notifications. No per-Round input checkpoint is introduced.
Image/provider systems and product HTTP/frontend
changes remain outside these stages.

`runner.catalogue.interface/service` takes a Server datasource and live runner
registry. `(:for-user catalogue)` binds a trusted user id and returns `:report!`,
`:connect!`, `:snapshot`, `:signal`, and `:validate-directory!`. Reports persist
name/directories and ownership. Online status comes only from live connections,
so reopened catalogues retain metadata but start offline with a fresh registry.
The signal emits `{:kind :snapshot|:delta :runners {id row-or-patch}}`.

Creation validation requires a currently online Runner and a reported directory;
it returns the fixed runner/workdir binding. Never reapply it to existing tool
execution: removing a reported directory affects only new sessions. Product
creation still needs to call this validator and freeze its configuration/skill
catalogue. No product HTTP routes, CLI metadata handshake or frontend migration
are added by these host APIs.

## Focused verification

Every namespace runs on its own against the `my-agent-missionary` project, which
already carries the generated BAML classpath:

```sh
bin/test-one project:my-agent-missionary ns:com.zihao.agent-session.service-test
bin/test-one project:my-agent-missionary ns:com.zihao.agent-session.fork-test
bin/test-one project:my-agent-missionary ns:com.zihao.agent-session.turn-cancellation-test
bin/test-one project:my-agent-missionary ns:com.zihao.agent-runner-server.catalogue-test
bin/test-one project:my-agent-missionary ns:com.zihao.agent-session-index.service-test
bin/test-one project:my-agent-missionary ns:com.zihao.agent-model.baml-relay-test
bin/test-one project:my-agent-missionary ns:com.zihao.agent-flow.flow-transport-test
bin/test-one project:my-agent-missionary ns:com.zihao.agent-runner-execution.execution-test
bin/test-one project:my-agent-missionary ns:com.zihao.agent-runner-server.delivery-test
clj-kondo --lint components/agent-session components/agent-runner-server
```

Each run uses a fresh JVM with disposable SQLite fixtures, so a single namespace
can exceed ten seconds; none of them starts an application server or uses a
running application database. The full brick suite is the human-run
`bin/polyc test project:my-agent-missionary`.

The BAML tests exercise the generated Java SDK and in-process Fixture without
calling an external provider.

The server tests control local write callbacks independently of incoming ACKs:
write-busy aggregation, 12-slot packets, ordered discrete values and terminals,
slot-local failure, cancellation and stale old-source callbacks.

## Runner v2 verification

The product Runner is `components/my-agent-runner`; `runner.client` remains a
JVM fixture harness. Shared admission/wire/result code is reused by the native
product without Missionary/JDBC dependencies. The authenticated host adapter and
remaining product integration boundary are documented in
[Runner v2](../../docs/decisions/missionary-runner-v2.md).

The product host lives in `bases/my-agent-missionary`.
See [product backend configuration and HTTP/WS contract](../../docs/dev/missionary-product-backend.md)
for startup, trusted administrator bootstrap, model/media routes and verification
limits. The existing My Agent Web frontend is adapted independently.

From the repo root, run only the focused runner suites:

```bash
bin/test-one project:my-agent-missionary ns:com.zihao.agent-runner-server.server-test
bin/test-one project:my-agent-missionary ns:com.zihao.agent-runner-execution.client-test
bin/test-one project:my-agent-missionary ns:com.zihao.agent-runner-server.delivery-test
bin/test-one project:my-agent-missionary ns:com.zihao.agent-runner-server.catalogue-test
```
