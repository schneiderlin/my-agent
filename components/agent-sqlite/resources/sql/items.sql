CREATE TABLE IF NOT EXISTS items (
  id TEXT PRIMARY KEY, owner TEXT NOT NULL, updated INTEGER NOT NULL,
  content_edn TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS items_owner ON items(owner, updated DESC);

-- A comment or question keeps its position when edited or resolved. The
-- operation that changed it also has its own row, including the prior text.
CREATE TABLE IF NOT EXISTS item_activity (
  position INTEGER PRIMARY KEY, item TEXT NOT NULL, id TEXT NOT NULL UNIQUE,
  pending INTEGER NOT NULL, entry_edn TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS item_history ON item_activity(item, position);
CREATE INDEX IF NOT EXISTS item_pending ON item_activity(item) WHERE pending=1;

CREATE TABLE IF NOT EXISTS item_receipts (
  owner TEXT NOT NULL, request TEXT NOT NULL, command_edn TEXT NOT NULL,
  item TEXT NOT NULL, entry TEXT NOT NULL, PRIMARY KEY(owner, request)
);
