-- Account-owned Thread tags: a private vocabulary per account plus its
-- many-to-many assignment to Threads.
--
-- The vocabulary is authoritative relational state rather than a summary field:
-- a rename rewrites one row and every Thread follows, and a delete erases its
-- assignments in the same transaction. There are no foreign keys, matching the
-- rest of this datasource family: the session store erases a Thread's
-- assignments in the transaction that deletes the Thread.
CREATE TABLE IF NOT EXISTS account_tags (
  id TEXT PRIMARY KEY, user_id TEXT NOT NULL, name TEXT NOT NULL,
  color TEXT NOT NULL, created_at INTEGER NOT NULL
);

-- Case-sensitive on purpose: the product keeps the spelling the account typed,
-- and two spellings of one word are two tags. Trimming happens before the write.
CREATE UNIQUE INDEX IF NOT EXISTS account_tags_user_name ON account_tags(user_id, name);

CREATE TABLE IF NOT EXISTS session_tags (
  session_id TEXT NOT NULL, tag_id TEXT NOT NULL,
  PRIMARY KEY (session_id, tag_id)
);

CREATE INDEX IF NOT EXISTS session_tags_tag ON session_tags(tag_id);
