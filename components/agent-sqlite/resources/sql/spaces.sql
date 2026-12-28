CREATE TABLE IF NOT EXISTS space_bots (
  id TEXT PRIMARY KEY, owner TEXT NOT NULL, name TEXT NOT NULL,
  definition TEXT NOT NULL, settings TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS space_bots_owner ON space_bots(owner);
CREATE TABLE IF NOT EXISTS spaces (id TEXT PRIMARY KEY, name TEXT NOT NULL, creator TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS space_avatars (
  kind TEXT NOT NULL, target TEXT NOT NULL, version TEXT NOT NULL UNIQUE, image BLOB NOT NULL,
  PRIMARY KEY(kind,target)
);
CREATE TABLE IF NOT EXISTS space_members (
  space TEXT NOT NULL, member TEXT NOT NULL, generation TEXT NOT NULL, PRIMARY KEY(space,member)
);
-- Leave keeps the conversation, but invalidates the subscription generation.
CREATE TABLE IF NOT EXISTS space_subscriptions (
  space TEXT NOT NULL, bot TEXT NOT NULL, session TEXT NOT NULL UNIQUE,
  generation TEXT, PRIMARY KEY(space,bot)
);
CREATE TABLE IF NOT EXISTS space_posts (
  seq INTEGER PRIMARY KEY, space TEXT NOT NULL, author TEXT NOT NULL,
  kind TEXT NOT NULL, body TEXT NOT NULL, created INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS space_history ON space_posts(space,seq);
CREATE TABLE IF NOT EXISTS space_wakes (space TEXT NOT NULL, bot TEXT NOT NULL, created INTEGER NOT NULL);
CREATE INDEX IF NOT EXISTS space_wake_window ON space_wakes(created);
CREATE TABLE IF NOT EXISTS space_links (
  thread TEXT PRIMARY KEY, space TEXT NOT NULL, bot TEXT NOT NULL, generation TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS space_links_bot ON space_links(space,bot);
CREATE TABLE IF NOT EXISTS space_compute (
  space TEXT NOT NULL, provider TEXT NOT NULL, machine TEXT NOT NULL, quota INTEGER NOT NULL,
  generation TEXT NOT NULL, PRIMARY KEY(space,machine)
);
CREATE TABLE IF NOT EXISTS space_sandboxes (
  thread TEXT PRIMARY KEY, owner TEXT NOT NULL, machine TEXT NOT NULL, provider TEXT NOT NULL,
  grant_id TEXT NOT NULL, state TEXT NOT NULL, touched INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS space_bot_threads (
  thread TEXT PRIMARY KEY REFERENCES sessions(id) ON DELETE CASCADE,
  bot TEXT NOT NULL, kind TEXT NOT NULL
);
-- Sharing work permanently revokes its private Inbox route, even after detach.
CREATE TABLE IF NOT EXISTS space_private_work (
  child TEXT PRIMARY KEY REFERENCES sessions(id) ON DELETE CASCADE,
  parent TEXT NOT NULL REFERENCES sessions(id) ON DELETE CASCADE
);
-- Detaching does not remove earlier Space instructions from the model context.
CREATE TABLE IF NOT EXISTS space_shared_history (
  thread TEXT PRIMARY KEY REFERENCES sessions(id) ON DELETE CASCADE
);
INSERT OR IGNORE INTO space_shared_history SELECT thread FROM space_links;
