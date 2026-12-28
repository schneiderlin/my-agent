# Code Intelligence worker

The desktop Runner starts this process on the first definition lookup. It sends
source text over private stdio, first for dependency discovery and then for
resolution. Only the Runner reads Git, approves directories and issues navigation
handles. See the [architecture decision](../../docs/decisions/my-agent-code-intelligence.md).

The [batch scanner](../../development/code-facts/README.md) and the worker share
`code-intelligence.kondo/variants`. It scopes definitions, references and binding
IDs to a file and language before either consumer resolves them. The scanner
reads trusted local files in batches; the worker only receives authorized text.
The `code-intelligence.review` namespaces run in the scanner, not in the worker.

## Semantic review

[review/facts](src/code_intelligence/review.clj) takes a source path, parsed forms,
the matching `kondo/variants` entry and repository settings. Pass `:project-prefix`
for project calls, `:frame-db` for a qualified RF2 database accessor and
`:scope-class` for CSS scope tracking. Deduplicate identical facts across the
two `.cljc` variants before transacting. Run `review/findings` on a pinned
Datahike value containing all files in scope so callers and duplicate groups
can be joined. The library returns evidence without applying verdicts.

For [local nREPL exploration](../../development/code-facts/README.md#analyze-once-query-repeatedly),
`review.explore` builds an immutable storeless DB. Its optional var index joins
`:code/refers` to `:code/defines` by qualified name and `:lang`. `:code/from`
identifies the enclosing var when known. These queries require no Runner API,
and the desktop worker does not accept Datalog or eval requests.

## Build and test the worker

The build uses Corretto 21.0.12.1, Clojure CLI and native clj-kondo 2026.08.04.
Run from the repository root:

```sh
mise exec -- javac -d projects/code-intelligence/classes projects/code-intelligence/java/JavaFacts.java
mise exec -- bin/test-one project:code-intelligence ns:code-intelligence.core-test
```

Both desktop build scripts compile the adapters, copy the dependency jars and
clj-kondo, and link a private Java runtime. Opening Diff alone does not start it.

Each query pins a Datahike value containing resolved use spans and declaration
locations. The worker retains up to two input sets per scope and four scopes.
The input set includes the profile, snapshot, caller and every supplied file's
path and blob. A replacement starts from the empty branch value. It cannot see a
previous callee. After 90 seconds idle the process exits and releases its caches.

Discovery uses explicit Java imports and same-package type names or clj-kondo
namespace information. It does not run a build or fetch libraries. The Runner
limits discovery to 24 additional files and the protocol to 4 MiB per request.
Unavailable or unresolved results do not establish that a definition is absent.
