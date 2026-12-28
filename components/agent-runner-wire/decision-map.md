# Decision map

- [Runner v2: native execution and Server-owned delivery](../../docs/decisions/missionary-runner-v2.md)
  Constrains the wire protocol this brick owns: versioned handshake, request/reply
  RPC, machine result validation (image bounds are sized arithmetically, never by
  decoding the payload on the Jolt Runner), and the rule that durable delivery
  stays outside the socket.

- [Missionary Backend Brick Layout](../../docs/decisions/missionary-brick-layout.md)
  Constrains the native edge: the Jolt runner requires this brick's leaf
  namespaces (`wire`, `result`, `execution.core`) only, so `next.jdbc`, Ring and
  other JVM-server libraries must not enter it; they belong to
  `agent-runner-execution` and `agent-runner-server`.
