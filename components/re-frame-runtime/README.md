# Re-frame Runtime

Public API root:

- `com.zihao.re-frame-runtime.interface`
- `com.zihao.re-frame-runtime.interface.flow` for live Missionary resources

Internal namespace prefix:

- `com.zihao.re-frame-runtime.*` except `interface`

Responsibilities:

- re-frame2 app, frame, path, and module-shape primitives.
- Frontend conventions shared by Synapse re-frame2 applications.
- pair2 preload namespace for agent-side runtime inspection.
- Live resource ownership and reconnects. Register a `flow/ingest` method for
  each state resource. Dispatch `[flow/acquire-id {:key k :owner owner :url url}]`
  with `k` shaped as `[scope resource-id params]`, read `(flow/resource db k)`,
  and dispatch `[flow/release-owner-id owner]` when the owner leaves. Event-only
  streams use `:mode :events` and `:on-value` instead of an ingest method.

This module does not own backend APIs, persistence semantics, product pages, or
app-specific feature state or reusable visual components.

For CLJS tests, see [Testing re-frame2 views as Hiccup](../../docs/dev/re-frame2-view-testing.md) for
subscription fixtures, shallow queries and dispatch capture.
