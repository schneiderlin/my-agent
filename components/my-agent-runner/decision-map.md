# Decision Map

Canonical decisions:

- [Global search](../../docs/decisions/my-agent-global-search.md)
  Affects: optional Desktop Embedding Worker installation and lifecycle.
- [Datalevin business store](../../docs/decisions/my-agent-datalevin.md)
  Affects: Desktop update admission and rollback boundaries.

- [My Agent Desktop](../../docs/decisions/my-agent-desktop.md)
  Affects: local JVM ownership, profile switching and application updates.
  [Implementation plan](../../docs/impl_plan/my-agent-desktop.md)

- [My Agent：Space、Bot 与 Sandbox](../../docs/decisions/my-agent-spaces.md)
  Affects: workspace lifecycle, opt-in Windows Native sharing and isolation guarantees.

- [My Agent Code Intelligence](../../docs/decisions/my-agent-code-intelligence.md)
  Affects: source access, analysis worker isolation and versioned fact queries.

- [Runner v2](../../docs/decisions/missionary-runner-v2.md)
  Affects: current native execution/ledger APIs, JSON v2-only RPC, Server-owned
  poll/ACK delivery, structured result/image persistence, on-demand queries and
  directory reports. Supersedes the v1 wire/sequence/delivery entries below for
  the v2 product; existing kernel modules remain outside its advertised tools.

- [My Agent Context Compaction](../../docs/decisions/my-agent-context-compaction.md)
  Affects: typed `agent.compact/status` and `agent.compact/request!` host calls,
  original cell/generation attribution, boundary-only Server scheduling, and
  preserving the live Jolt heap without inspection, snapshots, or reset.

- [My-Agent BAML RLM](../../docs/decisions/my-agent-baml-rlm.md)
  Affects: typed `agent.rlm` host bridge, original cell/generation attribution,
  non-blocking mutation receipts, cleanup confirmation and no Runner model loop.

- [My-Agent Jolt Kernel / PTC](../../docs/decisions/my-agent-jolt-kernel.md)
  Affects: accepted, pending-acceptance single-eval execution profile,
  Runner-owned per-Thread kernels, ordered cells and host-call admission,
  state-loss/Stop/Restart boundaries, managed-process ownership and bounded output.

- [My-Agent MCP Integration](../../docs/decisions/my-agent-mcp-integration.md)
  Affects: v1 adds no Runner MCP transport and no new tool kind. A future
  machine-local MCP transport must add a wire operation and reuse the portable
  `agent-mcp` protocol core instead of growing a second MCP implementation;
  side-effecting local MCP tools inherit this brick's durable execution identity.

- [My Agent Feedback And Notifications](../../docs/decisions/my-agent-feedback-notifications.md)
  Affects: installation-wide notification preference, native permission state,
  bounded Web-to-native requests, macOS and Windows delivery/click activation,
  and the rule that Runner transport is not a Thread-completion notification
  source.

- [The Runner window owns browser-level key defaults](../../docs/decisions/my-agent-runner-window-keys.md)
  Affects: the macOS `WKWebView` document-start Backspace guard, the rule that
  editable targets keep Backspace, and why the Windows Runner (WebView2) installs
  nothing.

- [My Agent Chat Links](../../docs/decisions/my-agent-chat-links.md)
  Affects: native URL and path commands validate HTTP(S), configured-directory
  containment, active-workdir containment, existence, traversal, and symlinks.

- [My Agent Runner Release Channel](../../docs/decisions/my-agent-runner-release-channel.md)
  Affects: where a Runner learns about a newer build (a static manifest on the
  paired Server origin), the manifest schema and its same-origin/yank rules, the
  rule that a check opens a download page instead of replacing the application,
  and the single source of the shipped version that both packaging projects and
  the transport `hello` report.

- [My-Agent BAML Server / Runner Boundary](../../docs/decisions/my-agent-baml-server-runner.md)
  Affects: Runner-wide stable execution identity; durable SQLite acceptance,
  result-before-send and ACK-before-cleanup; contiguous settled watermark and
  deduplication compaction; fatal storage failures without fallback; missing
  results after restart become failures without reruns or process adoption;
  pre-worker storage initialization remains recoverable in the desktop shell,
  with stable non-secret support codes, copyable diagnostics and retry actions;
  core diagnostics use closed-schema JSON Standard/Detailed logging and reject
  payloads, credentials, paths, raw exceptions and arbitrary caller fields;
  runtime integration requires one Runner per machine/OS user and keeps live
  process management separate from execution-record cleanup; shell output
  consumption cursors remain Server-owned while Runner reads requested offsets.
  Directory listing and content search are shell calls, not dedicated tools, so
  they carry no separate availability rule.
  Shell calls resolve workdir-scoped mise JSON locally without implicit installs;
  inherited < mise < per-call values, fail closed on broken explicit/discovered
  mise, never log environment values, and retain normal shell/process ownership.
  Local context returns data for Server-owned prompts; persistent directory
  choices do not sandbox filesystem access or mutate existing Thread bindings.
  Runner-local Thread worktree overrides determine the effective directory for
  shell, file tools, and desktop Git inspection.
  Desktop persists Server/account pairs and activates only one at a time; switching
  preserves credentials, Runner IDs and isolated ledgers, requires idle tools/shells
  but not ACK completion, and keeps shared directory choices. Explicit sign-out
  revokes only the selected identity after delivery. WebView workspace entry uses
  owner-confirmed session handoff, never a saved Runner token as browser login.
  Old single-account desktop identities are not migrated.
  Runtime delivery retries completed unACKed results with durable per-sequence
  exponential-backoff deadlines independently of connection establishment,
  without reconciliation/readiness barriers. Reconnect makes retained results
  immediately due without resetting attempt history. Stopping a Server
  agent loop does not automatically cancel legacy Runner-accepted tools or kill processes;
  per-call settlement records a skipped result only before durable acceptance,
  preserving existing executions/results and rejecting late execute duplicates;
  explicit agent-requested kill tools remain ordinary calls, not automatic
  Thread/Turn cancellation.
  Orderly Runner shutdown still saves in-flight results and cleans owned groups
  without waiting for network ACK.
  Windows x64 uses explicitly selected PowerShell/cmd syntax, pre-model shell
  context, suspended-spawn Job Objects with forceful kill/kill-on-close,
  non-inherited handle locks, owner-only credential DACLs and system SQLite;
  console-event cleanup and clean-machine distribution are not promised. The
  desktop host consumes the same platform-neutral native-state and command
  contract as both bundled and Server-delivered Runner UI; OS-native shell and
  lifecycle implementations remain separate adapters. A second Windows launch
  activates the existing tray host when available rather than showing a duplicate
  generic startup failure.

- [Missionary Backend Brick Layout](../../docs/decisions/missionary-brick-layout.md)
  Constrains this brick's dual role: it is both a Polylith brick and the Jolt
  project root. Its `deps.edn` declares `synapse/agent-runner-wire` under a
  non-`poly/` name so Polylith ignores the entry, and only that brick's leaf
  namespaces may appear on the native boot path.
