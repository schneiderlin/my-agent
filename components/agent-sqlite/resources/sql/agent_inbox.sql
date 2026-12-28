CREATE TABLE IF NOT EXISTS agent_inbox (
  position   INTEGER PRIMARY KEY,
  id         TEXT NOT NULL UNIQUE,
  session_id TEXT NOT NULL,
  kind       TEXT NOT NULL,
  delivery   TEXT NOT NULL CHECK (delivery IN ('steer', 'enqueue')),
  message_edn TEXT NOT NULL,
  consumed   INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS agent_inbox_pending
  ON agent_inbox (session_id, position) WHERE consumed = 0;
