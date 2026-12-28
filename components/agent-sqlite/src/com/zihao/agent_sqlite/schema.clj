(ns com.zihao.agent-sqlite.schema
  "Schema DDL as classpath SQL resources, one file per owning table set.

   Every table in this datasource family is visible in one directory
   (`resources/sql/`), while the brick that owns a table still decides when to
   create it. Statements are idempotent (`CREATE TABLE IF NOT EXISTS`), so
   `ensure!` may run on every open and on every test fixture.

   Schema setup is a write, so it runs under the shared writer gate. The gate is
   a `locking` form, so a caller that already holds it (for example a store's
   `open!`) nests harmlessly."
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [com.zihao.agent-sqlite.writer :as writer]
            [next.jdbc :as jdbc]))

(def ^:private sql-dir "sql")

(defn- resource-path
  "A bare file name, resolved inside this brick's resource directory. Callers
   name a schema, not a classpath, so a stray path cannot escape it."
  [file]
  (when-not (and (string? file) (re-matches #"[a-z0-9_]+\.sql" file))
    (throw (ex-info "Schema resource name must be a bare .sql file name"
                    {:code :invalid_schema_resource :file file})))
  (str sql-dir "/" file))

(defn statements
  "The individual statements in one schema file. Each statement ends at a
   `;` that closes a line or the file, which keeps multi-statement files
   readable without a real SQL parser."
  [sql]
  (->> (str/split sql #";\s*(?:\r?\n|$)")
       (map str/trim)
       (remove str/blank?)))

(defn- read-sql [file]
  (let [path (resource-path file)]
    (if-let [resource (io/resource path)]
      (slurp resource)
      (throw (ex-info "Missing schema resource"
                      {:code :missing_schema_resource :resource path})))))

(defn ensure!
  "Create this schema file's tables and indexes when they are absent.
   Idempotent, and safe to call again on a database that already has them."
  [db file]
  (let [statements (statements (read-sql file))]
    (writer/with-write-lock db
      (doseq [statement statements]
        (jdbc/execute! db [statement])))
    db))
