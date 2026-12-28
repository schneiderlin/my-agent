(ns com.zihao.agent-skill.interface
  "Server-owned skill packages, and the lazy `load_skill` capability the
   Missionary product host installs for Sessions that have any.

   The host scans `<data-dir>/server-skills` once per Session creation, freezes
   the merged rows into `:creation-context :skills`, and freezes the tool into
   that Session's definition. Nothing here talks to a Runner."
  (:require [com.zihao.agent-skill.catalog :as catalog]
            [com.zihao.agent-skill.load :as load]))

(def load-skill-tool
  "Name of the Server-side loading tool (\"load_skill\"). The prompt's `[server]`
  rows point at it, and it is the key of the tool task in `tool-tasks`."
  catalog/load-skill-tool)

(def server-scope
  "The `:scope` value that marks a catalog row as belonging to the Server
  (\"server\") rather than to a Runner."
  catalog/server-scope)

(def server-source
  "The `:source` value stamped on every row scanned from the Server's skill
  directory (\"server-skills\")."
  catalog/server-source)

(def tool-definition
  "The `load_skill` tool descriptor a Session freezes into its definition:
  `{:name \"load_skill\" :description :input-schema}`, whose model-facing schema
  requires `name` and accepts an optional package-relative `file`
  (`references/notes.md`). Property names are the wire spelling because they are
  the model's contract."
  load/tool-definition)

(defn catalog
  "Scans one skill root for the readable Server packages.

  Parameters:
  - `root` — directory holding one subdirectory per package, each with a
    `SKILL.md` and an optional non-recursive `references/` directory; a string
    path, a `java.io.File`, or blank/absent.

  Returns: vector of rows `{:name :description :package :scope :source}` ordered
  by package directory name. A package that cannot be read, has no `SKILL.md`,
  or lacks a usable frontmatter header is skipped rather than fatal, a duplicate
  frontmatter name keeps the first package in that order, and an absent or blank
  root is simply no feature (an empty vector)."
  [root]
  (catalog/catalog root))

(defn merge-catalog
  "Merges Runner-visible rows with Server rows into one session catalog.

  Parameters:
  - `runner-rows` — rows the Runner reported, in its order.
  - `server-rows` — rows from `catalog`, in scan order.

  Returns: vector with every Runner row first, then the Server rows whose
  frontmatter `:name` no Runner row already claimed. One name resolves to one
  loading path, and the Runner row wins because the model can read that package
  with Runner tools."
  [runner-rows server-rows]
  (catalog/merge-catalog runner-rows server-rows))

(defn server-rows
  "Reads the Server rows already frozen into one Session config.

  Parameters:
  - `config` — the Session's frozen config map; `[:creation-context :skills]`
    is read.

  Returns: vector of the rows whose `:scope` is `server-scope`; empty when the
  Session has none."
  [config]
  (catalog/server-rows config))

(defn tool-tasks
  "Builds the Session service's `:server-tools` map for the `load_skill` tool.

  Parameters:
  - `options` — map:
    - `:root` — the Server skill root the rows were scanned from.
    - `:config` — the Session's frozen config carrying
      `[:creation-context :skills]`.

  Returns: `{\"load_skill\" task-fn}` where `task-fn` is a cold
  `[context call]` task resolving the call against the frozen rows, or `{}` when
  there are no Server rows and the frozen definition does not select the tool."
  [options]
  (load/tool-tasks options))

(defn load-value
  "Resolves one `load_skill` call against a Session's frozen rows.

  Reads the package content fresh at call time, so editing `SKILL.md` or adding a
  `references/` file applies on the next load without a new Session, while a
  package renamed or removed since creation fails instead of silently loading
  different content.

  Parameters:
  - `root` — the Server skill root the rows came from.
  - `rows` — the Session's frozen catalog rows.
  - `call` — tool call map `{:args args}`; `args` may use string or keyword keys:
    - `\"name\"` — required; non-blank skill name from the frozen rows.
    - `\"file\"` — optional; a package-relative path such as
      `references/notes.md`, which must be one of the files the package exposes
      now. Omitted loads `SKILL.md`.

  Returns: the structured payload the Session commits as the tool result's
  `:value` — `{\"name\" \"scope\" \"files\" \"body\"}` for a `SKILL.md` load or
  `{\"name\" \"scope\" \"file\" \"content\"}` for a reference file, with
  `\"truncated\" true` when the text was cut to the 50000-byte limit.

  Throws `ex-info` with `:code :invalid_skill_call` for a blank name, `:code
  :unknown_skill` for a name outside the session catalog, `:code
  :runner_scope_skill` when the name is a Runner skill, `:code
  :skill_file_missing` for a file the package does not expose or cannot be read,
  and `:code :skill_not_installed` when the package directory is gone. Every
  throw carries `:skill/server-tool true`, so the session loop reports it to the
  model as a tool failure instead of ending the runtime."
  [root rows call]
  (load/load-value root rows call))
