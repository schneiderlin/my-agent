# Decision Map

Canonical decisions:

- [My Agent Web Resource Model](../../docs/decisions/my-agent-web-resource-model.md)
  Affects: the relay is the only LLM-facing component; it owns prompt/tool
  rendering, provider calls, streaming, retries, traces, and usage attribution,
  and owns no domain facts, resource state, auth, or browser delivery.

- [My Agent Model Retries](../../docs/decisions/my-agent-model-retries.md)
  Affects: three total attempts, exponential backoff, no retry after visible
  content, provider continuity, and per-attempt trace visibility.

- [My Agent Model Errors](../../docs/decisions/my-agent-model-errors.md)
  Affects: stable category/stage errors, trusted internal diagnostics, and a
  separate safe projection for user-facing surfaces.

- [Missionary model configuration and SDK execution](../../docs/decisions/missionary-model-config.md)
  Affects: exact structured context-overflow codes and the Missionary Java
  caller's frozen execution/current credential boundary.

- [My-Agent Custom Model Providers](../../docs/decisions/my-agent-custom-model-providers.md)
  Affects: custom provider protocols, explicit positive output budgets,
  reasoning replay rules, and frozen Thread model selections.

- [My Agent Context Compaction](../../docs/decisions/my-agent-context-compaction.md)
  Affects: the compaction program is a tool-free typed summary call; the
  caller still owns scheduling, cut selection, persistence, and replay.

- [My Agent Web Rewrite](../../docs/impl_plan/my-agent-web-rewrite.md)
  Affects: Phase 2 relay extraction and the boundary between the relay and the
  Jolt-compatible server.
