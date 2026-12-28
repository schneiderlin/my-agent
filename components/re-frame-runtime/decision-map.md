# Decision Map

Canonical decisions:

- [re-frame2 Runtime Extensions](../../docs/decisions/re-frame2-runtime-extensions.md)
  Affects: live resource ownership, reconnects and the `interface.flow` API.
- [Synapse Runtime Component Ownership](../../docs/decisions/synapse-runtime-components.md)
  Affects: this component owns shared re-frame2 bootstrap, app-db path, module,
  and pair2 runtime primitives behind its Polylith interface.
