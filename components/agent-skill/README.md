# agent-skill

Server-owned skill packages for the Missionary backend, and the lazy
`load_skill` capability that delivers them.

Administrators place Codex-compatible packages at
`<data-dir>/server-skills/<package>/SKILL.md`, optionally with a non-recursive
`references/` directory of text files. The root is global to every account and
is administered on the filesystem: no management UI, no HTTP route, no sqlite
table. An absent or empty root is exactly the feature being absent.

## What this brick owns

- **The scan** (`catalog`): packages under the root, ordered by directory name,
  deduplicated by frontmatter name, with unusable packages skipped instead of
  fatal.
- **The merge** (`merge-catalog`): Runner-reported rows in their reported order,
  then Server rows whose names do not collide. Runner rows win.
- **The tool** (`tool-definition`, `tool-tasks`, `load-value`): the model-facing
  `load_skill` descriptor, the per-Session tool map the session service installs
  as `:server-tools`, and the JSON payload one call returns.

Frontmatter parsing is deliberately the same scalar subset the Runner's own
discovery reads (`my-agent-runner.local-context`), so one package describes
itself identically on both sides.

## How the product host wires it

- `bases/my-agent-missionary/threads.clj` scans at creation when the selected Agent
  uses `load_skill`, and freezes the merged rows into `:creation-context :skills`.
  The frozen rows are the prompt catalog, the details projection in the browser,
  and the input to the frozen context-overhead estimate.
- `bases/my-agent-missionary/server.clj` merges this brick's tool map into the
  Session's `:server-tools`, which the session service dispatches before any
  Runner delivery, so loading a Server skill never needs a Runner.

## Load semantics

`load_skill(name, file?)` resolves the name against the Session's **frozen** rows
by package directory name, then reads the package from disk:

- the body and the `references/` file list are read fresh, so editing a package
  needs no new Session;
- adding or removing a package, or changing its frontmatter `name`/`description`,
  applies to new Sessions only;
- `file` must be one of the package's current `SKILL.md`/`references/<file>`
  entries, so traversal is structurally impossible;
- business failures are `ex-info` (`unknown_skill`, `runner_scope_skill`,
  `skill_not_installed`, `skill_file_missing`, `invalid_skill_call`), which the
  session loop shows the model as `Tool failed: ...`;
- output is one JSON payload capped at 50,000 UTF-8 bytes (`truncated: true`) and
  cut on a character boundary.

## Tests

`com.zihao.agent-skill.catalog-test` and `com.zihao.agent-skill.load-test` in
`projects/my-agent-missionary`:

```
bin/test-one project:my-agent-missionary ns:com.zihao.agent-skill.catalog-test
bin/test-one project:my-agent-missionary ns:com.zihao.agent-skill.load-test
```
