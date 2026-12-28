# Decision Map

Canonical decisions:

- [Datalevin business store](../../docs/decisions/my-agent-datalevin.md)
  Affects: module composition, transaction ownership and instance cutover.
  [Six-phase plan](../../docs/impl_plan/my-agent-datalevin-search.md)
- [Global search](../../docs/decisions/my-agent-global-search.md)
  Affects: authorized projections, result evidence and embedding scheduling.

- [My Agent Desktop](../../docs/decisions/my-agent-desktop.md)
  Affects: loopback-only hosting, trusted startup and shutdown ownership.
  [Implementation plan](../../docs/impl_plan/my-agent-desktop.md)

- [My Agent：Space、Bot 与 Sandbox](../../docs/decisions/my-agent-spaces.md)
  Affects: Bot identity, Space sessions, Thread sharing and execution authority.
- [My Agent：Items、异步提问与静默结束](../../docs/decisions/my-agent-items.md)
  Affects: account-owned Items, question lifecycle, event sources and Agent tools.
- [Agent 自建 Trigger](../../docs/decisions/agent-triggers.md)
  Affects: host-registered timer and Item sources, tool permissions and management commands.
- [Cell 自顶向下设计](../../docs/decisions/cell-top-down.md)
  Affects: Cell workflow design reviews, hints, Run lifecycle, Attempt ownership, replay, checkpoints and durable waits.
- [Model-Facing Image Limits](../../docs/decisions/my-agent-model-image-limits.md)
  Affects: account-scoped image storage and reuse of tool-produced assets.
- [Shared Agent Runtime](../../docs/decisions/shared-agent-runtime.md)
  Affects: My Agent source policies, account isolation and runtime assembly.
- [Web Design System](../../docs/decisions/design-system.md#my-agent-design-system-selection)
  Affects: account design system preference and legacy fallback.
- [My Agent Agent Definitions](../../docs/decisions/my-agent-agent-definitions.md)
  Affects: tool registry, account directory, identity, Definition vs Runtime separation (`thread-runtime` capability registry), and behavior resolution for manual and delegated Threads.
- [Native FreeHand](../../docs/decisions/my-agent-agent-definitions.md#native-freehand)
  Affects: built-in selection, native runtime assembly and opt-in input tracing.
- [Missionary Session and Index Lifecycles](../../docs/decisions/missionary-session-lifecycle.md)
  Affects: migration of legacy learning and RLM history as permanently held, read-only sessions
  and product-side admission checks for every session mutation.
- [My Agent Post-Commit Hooks](../../docs/decisions/my-agent-post-commit-hooks.md)
  Affects: this base owns the hook runner and the first hook, automatic Thread
  naming — the policy is code (third accepted response, else a completed first
  Turn), titles use the account's MiniMax model, and the account preference
  `auto_thread_title` decides whether the Server names Threads at all.
- [Thread Messaging](../../docs/decisions/thread-messaging.md)
  Affects: `spawn_thread`/`send_message` send text only — they must not compose
  the `[from <handle>]` envelope, which the session journal boundary renders from
  `:source`; and the collaboration tools may not choose their own sender. Their
  receipts carry one `:ref` (`thread-reference/display`) and no id, so a ticket
  the model reads can never be passed where a handle is required; `read_thread`'s
  page is headed the same way.
- [Thread History Reading](../../docs/decisions/thread-history-reading.md)
  Affects: the `read_thread` tool forwards to the Session's bounded projection
  and adds no rendering of its own; a read never loads, starts or steers the
  Thread it reads.
- [Thread Discovery](../../docs/decisions/thread-discovery.md)
  Affects: `list_threads` forwards to the Session's row projection and names the
  caller as `:self`; the prompt tells the model to use it to resolve a name, not
  to explore.
- [My Agent Learning Workflow](../../docs/decisions/my-agent-learning-workflow.md)
  Affects: same-service coding/tutor selection at session creation, per-execution
  Server-owned agent definitions, the durable question/answer tool path,
  and roadmap tools with on-demand Agent reads and publication on the Session flow.
- [Review Annotations](../../docs/decisions/my-agent-review-annotations.md)
  Affects: the answer path spends the learner's pending annotations with the
  result it commits and tells a running runtime which ids it delivered afterwards;
  a Thread with no running runtime has nothing to repair.
- [Missionary Administrator Console](../../docs/decisions/missionary-admin-console.md)
  Affects: the host-owned administrator surface that reads another account's
  sessions, traces and media through the same live session resource owners use,
  and the write-only exception that lets an administrator rotate another user's
  provider credential.
- [My-Agent MCP Integration](../../docs/decisions/my-agent-mcp-integration.md)
  Affects: this base owns the v1 MCP wiring — freezing the per-Session MCP
  server set beside the agent definition and Server skill rows, merging the
  `agent-mcp` tool tasks into `:server-tools`, and holding account-scoped remote
  MCP endpoints and credentials on the Server only.
