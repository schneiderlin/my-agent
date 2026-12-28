CREATE TABLE IF NOT EXISTS inbox_triggers (
  id TEXT PRIMARY KEY, owner TEXT NOT NULL, thread TEXT NOT NULL,
  target TEXT, due INTEGER, record_edn TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS inbox_triggers_thread ON inbox_triggers(thread);
CREATE INDEX IF NOT EXISTS inbox_triggers_owner ON inbox_triggers(owner);
CREATE INDEX IF NOT EXISTS inbox_triggers_target ON inbox_triggers(target);
CREATE INDEX IF NOT EXISTS inbox_triggers_due ON inbox_triggers(due) WHERE due IS NOT NULL;

-- Keep creation receipts even after a user deletes a trigger during tool recovery.
CREATE TABLE IF NOT EXISTS inbox_trigger_receipts (
  thread TEXT NOT NULL, request TEXT NOT NULL, id TEXT NOT NULL,
  PRIMARY KEY(thread,request)
);
