# Decision map

- [Datalevin business store](../../docs/decisions/my-agent-datalevin.md)
  Affects: Message identity, branching, recovery and commit boundaries.
- [Model-Facing Image Limits](../../docs/decisions/my-agent-model-image-limits.md)
  Affects: working-context image selection across live turns, recovery and Fork.
- [Shared Agent Runtime](../../docs/decisions/shared-agent-runtime.md)
  Affects: shared execution, Inbox-derived pending state and host-specific capabilities.
- [Agent 自建 Trigger](../../docs/decisions/agent-triggers.md)
  Affects: Thread archive, recovery and deletion of managed triggers.
- [My Agent：Items、异步提问与静默结束](../../docs/decisions/my-agent-items.md)
  Affects: Turn completion when the host exposes `silent_finish`.
- [Roleplay Agent Environments](../../docs/decisions/roleplay-agent-environments.md)
  Affects: native executor scope and the boundary between Session and Character journals.
- [Missionary Session and Index Lifecycles](../../docs/decisions/missionary-session-lifecycle.md)
  Constrains snapshot-then-delta aggregation, the shared instance lifetime, and the
  rule that row tombstones survive slow-reader aggregation while fresh snapshots
  omit them. It also owns tool results: every committed output is normalized to
  the session envelope on write and on read
  (`com.zihao.agent-session.tool-result`), and the journal keeps only
  `tool-result/model-text`. Summary rows track the Thread's latest selection
  (`:model-id`/`:model-label` beside runner and workdir), so a list reader never
  joins a mutable catalogue.
- [Missionary Session Compaction](../../docs/decisions/missionary-session-compaction.md)
  Constrains when the session brick compacts a transcript and what the compacted
  state keeps.
- [My Agent Model Errors](../../docs/decisions/my-agent-model-errors.md)
  Constrains the loop's round failure: the model boundary keeps upstream
  diagnostics under `agent-session-state.failure/trusted-key`, `:round/failed`
  persists them with the round while publishing only `public-error`, and the
  `:report-round-failure!` runtime option is where a host records what a reader
  will never see.

- [My Agent Post-Commit Hooks](../../docs/decisions/my-agent-post-commit-hooks.md)
  Constrains the one observer a host may attach to committed durable events
  (`:on-committed!`): it runs on the session write path, so it records and hands
  off, never waits; the facts a judge may read come from the bounded execution
  head, and a generated value is written by a compare-and-set against what the
  judge saw.

- [Thread Messaging](../../docs/decisions/thread-messaging.md)
  Constrains My Agent's closed participant set, `:source` as a required field
  written only at the send boundary, and the single journal boundary where an
  agent message becomes `[from <handle>]` model text — the name itself comes from
  `agent-session-state.thread-reference/label`, so a sender reads under one name
  wherever it is named. Peer messages are user-role delivery, never tool results.

- [Missionary Administrator Console](../../docs/decisions/missionary-admin-console.md)
  Constrains cross-account reads: they reuse the owner's live session resource
  and projections as a passive observer, while user-scoped ownership predicates
  stay intact and cross-user access lives only in explicitly named functions.

- [Review Annotations](../../docs/decisions/my-agent-review-annotations.md)
  Constrains how a pending annotation is delivered: the learner's next reply
  spends it, on whichever channel that reply travels (a message, or the tool
  result a question's answer commits), and one renderer owns the model text. The
  answer commits the result and the spent drafts in one transaction, and only the
  carrying reply's `:value` stays free of what was pending.

- [Native FreeHand](../../docs/decisions/my-agent-agent-definitions.md#native-freehand)
  Affects: working context projection, revision commits, recovery and Fork.
