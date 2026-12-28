# Decision Map

Canonical decisions:

- [Global search](../../docs/decisions/my-agent-global-search.md)
  Affects: command panel, Search Tab, previews and source navigation.

- [My Agent Desktop](../../docs/decisions/my-agent-desktop.md)
  Affects: local session recovery and mode-specific sign-in and pairing surfaces.

- [My Agent：Space、Bot 与 Sandbox](../../docs/decisions/my-agent-spaces.md)
  Affects: Bot creation, Space membership and read-only shared Thread views.
- [My Agent：Items、异步提问与静默结束](../../docs/decisions/my-agent-items.md)
  Affects: the Items list, activity timeline and Needs me question view.
- [Agent 自建 Trigger](../../docs/decisions/agent-triggers.md)
  Affects: Triggers Workspace and Thread Detail management views.
- [My Agent Agent Definitions](../../docs/decisions/my-agent-agent-definitions.md)
  Affects: shared behavior editor, New Thread identity, Runtime, and Definition choices, and Thread Details.
- [My Agent Learning Workflow](../../docs/decisions/my-agent-learning-workflow.md)
  Affects: New Thread selects the Server-owned learning agent independently of
  the model; question cards and the roadmap follow the actual data in the
  Session flow, with review links back to the original question.

- [re-frame2 Runtime Extensions](../../docs/decisions/re-frame2-runtime-extensions.md)
  Affects: the browser transport runtime lives in `rf2/runtime/flow-connection`
  and registers internal handlers there, while `rf2/` keeps app-shell and domain
  registrations. That runtime reconciles visible Sessions against the route,
  so feature modules ask for a reconcile instead
  of acquiring the resource, and nothing is held before the flow endpoint exists.

- [My Agent Context Compaction](../../docs/decisions/my-agent-context-compaction.md)
  Affects: explicit custom-model budgets, read-only typed summary disclosures,
  and shared Playbook states for collapsed, expanded, active, failed,
  cancelled, and narrow presentations without user trigger controls.

- [My-Agent BAML RLM](../../docs/decisions/my-agent-baml-rlm.md)
  Affects: Server-owned collaboration projection, source/receipt/result display,
  direct controls, archive activity, logical Close versus pending cleanup,
  observed-token uncertainty and shared Playbook-first acceptance.

- [My Agent Chat Links](../../docs/decisions/my-agent-chat-links.md)
  Affects: Web owns destination classification, the SPA route allowlist, and the
  native capability check, and delegates machine-local actions to the Runner
  only when that capability is available.

- [My Agent Workspace Layout and EPUB Recents](../../docs/decisions/my-agent-workspace-layout-and-epub-recents.md)
  Affects: desktop Conversation slots, selection, Detail, Git views, preview tabs, layout presets and reader history.

- [My Agent Code Intelligence](../../docs/decisions/my-agent-code-intelligence.md)
  Affects: versioned definition results, candidate selection and Workspace navigation.

- [My Agent Knowledge Graph](../../docs/decisions/my-agent-knowledge-graph.md)
  Affects: the account-level graph workspace, browser-owned Canvas layout and
  physics settings, read-only graph inspection, ignored persisted positions,
  and the model-configured extraction entry point.

- [My Agent Feedback And Notifications](../../docs/decisions/my-agent-feedback-notifications.md)
  Affects: inline recovery feedback, toast/banner/modal boundaries, the
  account-level online Turn event flow, the shared turn-end notification policy,
  browser fallback, native-host delivery bridge, click-to-Thread behavior,
  browser-owned Thread attention in the list (running, unread, unread-failure),
  and optional session-only inbox responsibilities.

- [My-Agent Custom Model Providers](../../docs/decisions/my-agent-custom-model-providers.md)
  Affects: custom provider settings scenes/forms, the model editor's editable
  upstream-model presets, reasoning-effort and image-support model settings, and
  New Thread selecting a unified model catalog through `model_id`.

- [One Account Send Gesture](../../docs/decisions/my-agent-send-gesture.md)
  Affects: the account preference this app persists and renders as a settings
  switch, the composer panel that reads it, and the learning-answer dock, which
  applies the same gesture on its answer fields.

- [My Agent Backend Names](../../docs/decisions/my-agent-backend-names.md)
  Affects: this brick remains the shared My Agent Web frontend and is not named
  after either backend that serves it.
- [Web Design System](../../docs/decisions/design-system.md)
  Affects: `rf2.ui.design-system` selects Classic or Graphite; StyleX recipes
  are private implementation details, feature code owns domain composition and
  Appearance state, and actively iterated controls are demonstrated in Web UI
  Playbook before integration. Appearance selects the account's design system.
- [My-Agent BAML Server / Runner Boundary](../../docs/decisions/my-agent-baml-server-runner.md)
  Affects: the unified Settings workspace, capability-derived This Mac section,
  macOS WebView composition, and one-time desktop browser-session handoff.
- [My-Agent BAML Server Account Store](../../docs/decisions/my-agent-baml-server-account-store.md)
  Affects: the super-admin `/admin` account/key workspace, role-gated navigation,
  the account Settings surface, account-scoped thinking visibility,
  continued transport of hidden thinking activity, and filtering hidden
  thinking before consecutive tool-call grouping.
- [My Agent Server Authentication](../../docs/decisions/my-agent-server-authentication.md)
  Affects: initial HTTP 401 entering the signed-out login gate instead of
  retrying runtime discovery; the account-to-Thread inspection route, read-only
  shared conversation composition, suppressed mutation controls and persistent
  inspection framing.
- [Multi-Agent Control Plane Semantics](../../docs/decisions/multi-agent-control-plane.md)
  Affects: hidden embedded tool Threads stay out of the Thread list, remain
  inspectable without changing active Thread selection, and stream child
  activity into a dedicated popup.
- [PKM Agent Service Boundary](../../docs/decisions/pkm-agent-service.md)
  Affects: My Agent remains the sole first-party browser product while shared
  host-neutral chat code may also be composed by PKM against the BAML service.
  My Agent owns its folio presentation map while shared chat owns interaction,
  semantic structure, accessibility, and the usable default skin. Host layout
  also owns the desktop Thread rail width as browser-local UI state.
- [Synapse Dev Runtime Supervisor Semantics](../../docs/decisions/synapse-dev-runtime-supervisor.md)
  Affects: local development process ownership, app-group lifecycle, logs, and
  supervisor integration.
- [Shared Turn Materialization Semantics](../../docs/decisions/shared-turn-materialization.md)
  Affects: Web is a surface adapter for materialized turn facts, not the owner of shared turn semantics.
- [My Agent Learning Workflow](../../docs/decisions/my-agent-learning-workflow.md)
  Affects: user-message truncation is an explicit capability-gated history
  repair action; Web confirms the destructive suffix deletion and does not
  synthesize a prompt or alter the independent knowledge graph.
- [Thread Runtime Semantics](../../docs/decisions/thread-runtime.md)
  Affects: Web reads the frozen per-Thread selection (agent definition, model
  label, Runner/workdir binding) committed at creation; there is no runtime
  snapshot to project.
- [Thread Analytics Semantics](../../docs/decisions/thread-analytics.md)
  Affects: thread analytics source-of-truth and projections.
- [Web Tool Arg Display Semantics](../../docs/decisions/web-tool-arg-display.md)
  Affects: tool-call argument display in the web UI.
- [Foundation Template Semantics](../../docs/decisions/foundation-template.md)
  Affects: generic Jetty server lifecycle is delegated to
  `components/jetty-main`; my-agent-web owns product routes and
  agent-specific WebSocket publication semantics.
- [My-Agent BAML Agent Skill Catalog Policy](../../docs/decisions/my-agent-baml-agent-skills.md)
  Affects: the shared `/agent-config` page, its `agent-skills-config`
  capability gate, and the rule that the page changes only the system-prompt
  skill catalog while completions and explicit `$skill` mentions stay
  available.
- [My-Agent BAML Codex Authentication](../../docs/decisions/my-agent-baml-codex-auth.md)
  Affects: the `/providers` page, its unified ChatGPT and model API-key
  navigation, per-provider detail controls, and user-scoped credential status.

- [Composer Suggestions Come From The Thread](../../docs/decisions/my-agent-composer-suggestions.md)
  Affects: the composer host declares `:completions`; `$skill` reads the Session
  the shell already holds, so the composer issues no completion request of its
  own, and the old `:completion-endpoints` wiring is gone.

- [Missionary Thread Details](../../docs/decisions/missionary-thread-details.md)
  Affects: the thread-details drawer's read-only rendering from the live
  `:agent/session` snapshot plus the `:session/index` row, read-only Runtime
  and external preset display (hiding the catalogue model editor for external
  runtimes), its reconnect/load states, and exact `:last-usage` context-window
  display.

- [Missionary Model Configuration](../../docs/decisions/missionary-model-config.md)
  Affects: New Thread's Runtime selector (`:runtimes`) and model picker
  (`:model-options`) plus frozen selection (`:model-id`/`:model-label`, sent as
  `model_id`, or `:runtime`/`:preset_id` for external runtimes), while
  `:agent-*` stays the server-owned agent definition and the `learn-teach`
  workflow.

- [My Agent Web Resource Model](../../docs/decisions/my-agent-web-resource-model.md)
  Affects: client-owned resource composition, per-resource versions, full-state
  patches, collection windows, optimistic overlays, and scoped resync; the Web
  shell consumes resources rather than a session-global front state.

- [My Agent Web Translations Are Resources](../../docs/decisions/my-agent-web-i18n-resources.md)
  Affects: product copy lives in `resources/i18n` (`catalog.edn` plus one
  `messages/<locale>.edn` per locale), `rf2/i18n-messages` loads it at compile
  time, and `rf2/i18n` keeps only locale runtime wiring.

- [My Agent Web Xray Devtools](../../docs/decisions/my-agent-web-xray-devtools.md)
  Affects: the browser dev preload, opt-in Xray overlay, epoch history and
  Pair2, and why the Runner desktop GUI stays out of scope.

Relevant implementation plans:

- [Workspace Conversations](../../docs/impl_plan/my-agent-workspace-conversations.md)
- [My Agent Web Rewrite](../../docs/impl_plan/my-agent-web-rewrite.md)

- [Missionary Administrator Console](../../docs/decisions/missionary-admin-console.md)
  Affects: the admin console reuses the live `:agent/session` resource and its
  projections for another account's thread, trace and media, and its thread list
  stays a one-shot page instead of a live index subscription. The console page
  reads the resource the product lifecycle holds and never acquires the browser
  transport itself.
