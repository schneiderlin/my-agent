# Decision Map

Canonical decisions:

- [re-frame2 Runtime Extensions](../../docs/decisions/re-frame2-runtime-extensions.md)
  Affects: the surface registers session folds with the shared Flow runtime.
- [Agent Web JSON Wire Contract](../../docs/decisions/my-agent-web-wire-contract.md)
  Affects: the browser projection also owns formula parsing — authored `$…$`,
  `$$…$$`, `\(…\)` and `\[…\]` become `data-math` islands through
  `markdown-rendering.math-scan`, and the renderer keeps them as
  `math-rendering` islands rather than HTML.
- [My Agent Chat Links](../../docs/decisions/my-agent-chat-links.md)
  Affects: `link/destination-kind` classifies each destination on the client, and
  the renderer enables only actions the host can handle, leaving unclassified
  destinations inert.
- [Multi-Agent Control Plane Semantics](../../docs/decisions/multi-agent-control-plane.md)
  Affects: linked tool calls render as one inspectable row with the latest child
  activity rather than exposing their private trajectory inline.
- [My Agent Feedback And Notifications](../../docs/decisions/my-agent-feedback-notifications.md)
  Affects: live event flows use `:mode :events` plus the acquiring host's
  `:on-value` event; the shared runtime transports values but never presents
  them itself.
- [My Agent Web Resource Model](../../docs/decisions/my-agent-web-resource-model.md)
  Affects: conversation timeline windows and item resources, per-resource
  patches, idempotent item application, optimistic overlays, and scoped resync;
  shared chat no longer applies a session-global conversation replacement.
- [My Agent Model Errors](../../docs/decisions/my-agent-model-errors.md)
  Affects: a failed item carries `:error-code`/`:error-facts` from the shared
  classification plus the public round error. Each UI brick localizes the
  failure and its details. `:retryable` follows
  the classification, and the My Agent retry button only renders for an item with
  a step id.

- [Agent Web JSON Wire Contract](../../docs/decisions/my-agent-web-wire-contract.md)
  Affects: `wire` owns the single kebab-case/snake_case convention in both
  directions plus dynamic-key-map exceptions; Markdown never crosses the wire and
  `markdown` owns the browser projection; `http` is transport only and every host
  request goes through it for one error shape. Thread times arrive as epoch
  milliseconds and each UI brick's `timestamp/display` formats them.
- [Tool Call Compact Rendering Semantics](../../docs/decisions/tool-call-compact-rendering.md)
  Affects: `ui.tool-result.model` owns the per-tool summary/detail registry
  (compact-by-default, no white/blacklists); each UI brick's `conversation.render` renders
  every tool call as a one-line compact row and owns its expanded details.
- [Missionary Backend Brick Layout](../../docs/decisions/missionary-brick-layout.md)
  Affects: this browser brick may require only pure bricks, so the session state
  it folds (`agent-session-state`, a shared `.cljc`) stays JVM-free and the
  projection is derived client-side instead of arriving as a backend wire field.
- [Missionary Session and Index Lifecycles](..\/..\/docs\/decisions\/missionary-session-lifecycle.md)
  Affects: the session projection reads one result envelope per tool call —
  `:kind` for the outcome, `:output`/`:message` for the text, `:value` for
  structured rendering — and never infers an outcome from the payload shape.
  The thread selector's hover card renders the model from the row's frozen
  `:model-label`/`:model-id`; the shared selector never reads an `:agent-type`.
  Model vocabulary stays one-way: the create form and intent input carry
  `:model-id`/`"model_id"` and the picker list is `:model-options`, while
  `:agent-*` means the server-owned agent definition.

- [One Account Send Gesture](../../docs/decisions/my-agent-send-gesture.md)
  Affects: `preferences` owns the account-preference path, defaults,
  `enter-to-send?` and the one pure gesture rule (`submit-shortcut` /
  `submit-key?`); the composer hands the shortcut to the token input, the
  annotation editor asks `submit-key?` per keystroke, and every host
  text-submit surface reads the same preference.

- [Composer Suggestions Come From The Thread](../../docs/decisions/my-agent-composer-suggestions.md)
  Affects: the element owns the live text and the per-Thread draft is only a
  boundary checkpoint (blur / idle / unmount / send), seeded back by `:value-key`
  and submitted from the element's handle; a token value serializes back to text;
  a suggestion trigger mounts only when its source has items; `$skill` reads the
  Session's frozen catalog, `@`/`/` wait for a source, `#` is gone, and
  `:completions` gates the whole path.

- [Shared Modules Carry No Presentation](../../docs/decisions/shared-modules-carry-no-presentation.md)
  Affects: expose domain queries, events and rules; leave views and
  styles to `my-agent-classic-ui` and `my-agent-graphite-ui`.

- [Review Annotations](../../docs/decisions/my-agent-review-annotations.md)
  Affects: `ui.annotation.model/notes-by-reply` reads both carriers — a message's
  `:annotations` and a user-authored tool result's — so a note that left stops
  looking pending in the shared surface, and a host that replaces the answer row
  with its own card reads the note list the same way.
- [A Landing Marks Its Target As A Fact](../../docs/decisions/landing-highlight.md)
  Affects: the conversation's one-shot row landing goes through
  `re-frame-component.interface/land!` — centre, focus, flash, `data-landed` —
  and its stylesheet paints the resting mark; the surface still owns the row
  lookup, the folded tool group it opens, and when the landing is spent.

Relevant implementation plans:

- [My Agent Web Rewrite](../../docs/impl_plan/my-agent-web-rewrite.md)
