(ns com.zihao.agent-sqlite.interface
  "One in-process writer gate for every subsystem sharing a SQLite datasource,
   plus the classpath schema resources those subsystems own."
  (:require [com.zihao.agent-sqlite.schema :as schema]
            [com.zihao.agent-sqlite.writer :as writer]))

(defmacro ^{:clj-kondo/lint-as 'clojure.core/locking} with-write-lock
  "Runs body while holding the datasource's shared writer gate. Reads stay outside it.

  The gate is a `locking` form on the datasource value, so it serializes writers
  inside one process only and nests harmlessly when a caller that already holds
  it (for example a store's `open!`) writes again.

  Parameters:
  - `db` — SQLite datasource (or connection) whose monitor is the writer gate.
  - `body` — variadic rest parameter mirroring the gate macro's own `& body`:
    write forms executed under the gate; the last form's value is returned.

  Returns: the value of the last `body` form."
  [db & body]
  `(writer/with-write-lock ~db ~@body))

(defmacro ^{:clj-kondo/lint-as 'next.jdbc/with-transaction} with-write-transaction
  "Runs body as one complete SQLite write transaction under the shared writer gate.

  The gate is taken before the transaction opens, so no other in-process writer
  can interleave between transaction begin and commit.

  Parameters:
  - `[tx db]` — the destructured binding vector, unchanged from the transaction
    macro's own signature: `db` is the datasource the gate and the transaction
    are taken on, `tx` is bound to the open `next.jdbc` transaction connection
    for `body`.
  - `body` — variadic rest parameter mirroring the transaction macro's own
    `& body`: write forms executed inside the transaction; the last form's value
    is returned.

  Returns: the value of the last `body` form, committed when the transaction
  succeeds. A throw rolls the transaction back and propagates."
  [[tx db] & body]
  `(writer/with-write-transaction [~tx ~db] ~@body))

;; The bricks that own a table still call this themselves; the resource lives
;; here so every schema in the family is readable in one directory.
(defn ensure-schema!
  "Creates one schema file's tables and indexes when they are absent.

  Runs the file's statements under the shared writer gate. Statements are
  idempotent DDL, so this may run on every datasource open and in every test
  fixture. Each brick that owns a table decides when to call it.

  Parameters:
  - `db` — SQLite datasource the statements are executed on.
  - `file` — bare `.sql` file name resolved inside this brick's classpath
    `sql/` resource directory (for example `\"sessions.sql\"`); a path or any
    other name is rejected.

  Returns: `db`.

  Throws `ex-info` with `:code :invalid_schema_resource` when `file` is not a
  bare `.sql` file name, and `ex-info` with `:code :missing_schema_resource`
  when the resource is not on the classpath."
  [db file]
  (schema/ensure! db file))
