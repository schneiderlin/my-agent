# Decision map

- [Missionary Session and Index Lifecycles](../../docs/decisions/missionary-session-lifecycle.md)
  Constrains the session-delta contract this brick owns: one snapshot transfer,
  aggregated delta envelopes afterwards, tombstones kept by the aggregating side
  and dropped by readers, and no per-reader progress registry. It also owns the
  tool result envelope here (`com.zihao.agent-session-state.tool-result`):
  `:kind` decides the outcome, `:output` is the only model-facing text, and
  `:value` carries structure.

- [Thread History Reading](../../docs/decisions/thread-history-reading.md)
  Constrains this brick's `history` namespace: a read of another Thread is a
  projection over stored rows (never a runtime), it returns a bounded payload
  with a cursor and a truncation flag, and it is not the browser's interactive
  item projection.

- [Thread Messaging](../../docs/decisions/thread-messaging.md)
  Constrains this brick's `thread-reference` namespace: one value names a Thread
  for every reader (list row, history `:from`, model envelope, tool receipt,
  chip), `label` is the only name a caller passes back, `display` and `chip` never
  offer an id, and the live title wins on a chip.

- [Thread Discovery](../../docs/decisions/thread-discovery.md)
  Constrains this brick's `threads` namespace: the default row set is the user's
  own list (archived and forks behind flags, self always visible), each row
  reports its relation and carries handles rather than ids, and the list is
  bounded with `:total` and `:truncated?`.

- [My Agent Model Errors](../../docs/decisions/my-agent-model-errors.md)
  Constrains this brick's `failure` namespace: a round error keeps its trusted
  diagnostics under `failure/trusted-key` for durable storage and logs only, and
  `public-error` is the projection every reader-visible exit applies. The
  taxonomy (`classify-failure`) lives here so the Server, the browser and Lite
  share one answer about what a failure is and whether it is retryable.

(../../docs/decisions/missionary-brick-layout.md)
  Constrains this brick's purity: it is the `.cljc` state fold the browser
  requires, so it stays free of IO, JVM-only imports and server-only
  dependencies, and a projection both sides need lands here instead of in a
  second hand-kept browser copy.
