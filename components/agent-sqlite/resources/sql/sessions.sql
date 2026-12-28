-- Session execution storage: one row per Turn/Round/tool result, plus the list
-- summary, compaction records and deletion tombstones that surround them.
--
-- Complex payloads stay EDN, matching the decision that model content blocks
-- are not split into another table. There are no foreign keys: the runtime owns
-- referential integrity, and a hard delete erases a whole session's rows in one
-- transaction.
CREATE TABLE IF NOT EXISTS sessions (
  id TEXT PRIMARY KEY, user_id TEXT NOT NULL, metadata_edn TEXT NOT NULL,
  control_edn TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS turns (
  session_id TEXT NOT NULL, turn_id INTEGER NOT NULL, turn_edn TEXT NOT NULL,
  PRIMARY KEY (session_id, turn_id)
);

-- Private execution inputs. Never project prompts or tool schemas into chat history.
CREATE TABLE IF NOT EXISTS session_executions (
  execution_id INTEGER PRIMARY KEY, session_id TEXT NOT NULL, turn_id INTEGER NOT NULL,
  round_id INTEGER NOT NULL, started_at INTEGER NOT NULL, snapshot_edn TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS session_executions_turn ON session_executions(session_id, turn_id, execution_id);

CREATE TABLE IF NOT EXISTS rounds (
  session_id TEXT NOT NULL, turn_id INTEGER NOT NULL, round_id INTEGER NOT NULL,
  round_edn TEXT NOT NULL, PRIMARY KEY (session_id, turn_id, round_id)
);

CREATE TABLE IF NOT EXISTS tool_results (
  session_id TEXT NOT NULL, turn_id INTEGER NOT NULL, round_id INTEGER NOT NULL,
  tool_id TEXT NOT NULL, output_edn TEXT NOT NULL,
  PRIMARY KEY (session_id, turn_id, round_id, tool_id)
);

CREATE TABLE IF NOT EXISTS session_summaries (
  id TEXT PRIMARY KEY, user_id TEXT NOT NULL, summary_edn TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS session_summaries_user ON session_summaries(user_id);

CREATE TABLE IF NOT EXISTS session_compactions (
  session_id TEXT NOT NULL, sequence INTEGER NOT NULL,
  cut_turn_id INTEGER NOT NULL, cut_round_id INTEGER NOT NULL,
  record_edn TEXT NOT NULL, PRIMARY KEY (session_id, sequence)
);

CREATE TABLE IF NOT EXISTS deleted_sessions (id TEXT PRIMARY KEY);
