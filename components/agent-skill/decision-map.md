# Decision map

- [My-Agent Server-Owned Global Skills](../../docs/decisions/my-agent-server-skills.md)
  Affects: the Missionary `<data-dir>/server-skills` root, per-execution catalog
  selection, the `[server]` prompt rows, Runner-wins merge policy, and the
  Server-scope-only `load_skill` tool with its 50,000-byte payload map, which
  the session envelope renders as JSON text for the model.
- [Missionary Session and Index Lifecycles](../../docs/decisions/missionary-session-lifecycle.md)
  Constrains when a Turn or explicit retry picks up new Server packages.
- [Missionary Backend Brick Layout](../../docs/decisions/missionary-brick-layout.md)
  Constrains this brick as a server brick with filesystem IO, wired only from the
  product base.
