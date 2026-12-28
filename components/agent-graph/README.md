# agent-graph

My Agent keeps a knowledge graph for each account. The graph API exposes claims, evidence, derivations and source labels. Joint derivations get a temporary connector in the browser. They remain single records in storage.

`interface/datalevin.clj` writes the graph and message coverage together. The SQLite server still uses `store.clj` and `wire.clj` for account files, which the Datalevin migration can read. There is no third-party folder importer. Use only synthetic messages and claims in tests.

The merge planner resolves local claim ids before comparing derivations. A rule requires all of its premises. A new shortcut can be omitted when the graph already proves its conclusion, but extraction never deletes prior evidence. The first assertion defines a claim and later wordings are searchable.

Coverage uses a message id and visible text revision. Existing account fingerprints are accepted on read, including when migrating row ids to stable message ids. Changed text can be extracted again.

Run a focused check from the repository root:

```sh
bin/test-one project:my-agent-missionary ns:com.zihao.agent-graph.merge-test
```
