-- Server-owned Runner metadata. Connection presence is derived from the live
-- registry and is never stored, so a fresh Server starts with every Runner
-- offline while its directories and name survive.
CREATE TABLE IF NOT EXISTS runner_catalogue (
  id TEXT PRIMARY KEY, user_id TEXT NOT NULL, name TEXT NOT NULL,
  directories_edn TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS runner_catalogue_user ON runner_catalogue(user_id);
