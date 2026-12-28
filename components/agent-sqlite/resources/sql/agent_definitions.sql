CREATE TABLE IF NOT EXISTS agent_definitions (
  user_id TEXT NOT NULL,
  id TEXT NOT NULL,
  name TEXT NOT NULL,
  prompt TEXT NOT NULL,
  tool_ids TEXT NOT NULL,
  PRIMARY KEY (user_id, id)
);
