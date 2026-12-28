CREATE TABLE IF NOT EXISTS roleplay_environment (
  environment_id TEXT PRIMARY KEY,
  character_id TEXT NOT NULL,
  status TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS roleplay_active (
  character_id TEXT PRIMARY KEY,
  environment_id TEXT NOT NULL,
  grant_id TEXT NOT NULL UNIQUE,
  outstanding TEXT
);

CREATE TABLE IF NOT EXISTS roleplay_journal (
  position INTEGER PRIMARY KEY,
  recorded_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  character_id TEXT NOT NULL,
  grant_id TEXT NOT NULL,
  kind TEXT NOT NULL,
  call_id TEXT,
  data_edn TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS roleplay_history ON roleplay_journal(character_id, position);

CREATE UNIQUE INDEX IF NOT EXISTS roleplay_call ON roleplay_journal(grant_id, call_id, kind) WHERE call_id IS NOT NULL;

CREATE TABLE IF NOT EXISTS roleplay_trace (
  position INTEGER PRIMARY KEY,
  recorded_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
  character_id TEXT NOT NULL,
  grant_id TEXT NOT NULL,
  data_edn TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS roleplay_observations ON roleplay_trace(character_id, position);
