# My Agent

My Agent Desktop runs a local Clojure server, a Jolt Runner and a browser UI.
The same Runner can connect to a remote server. This checkout builds without
Synapse. It contains no user database, credentials, update channel or signing key.

After cloning or pulling, initialize the pinned [MIT workspace layout library](https://github.com/schneiderlin/re-frame-workspace)
before starting development or building Desktop on either platform:

```sh
git submodule update --init -- components/re-frame-workspace
```

`components/flow-transport` is an unmodified snapshot of Synapse at
`ceb98b6ff35c67a4eabece1c42783beed6f02761`. Change the transport upstream.
To refresh from a clean checkout, replace the directory with the contents of
`git -C ../synapse archive <revision> components/flow-transport`, update the
revision here and include deletions in the same commit. Building needs no
access to Synapse.

## Build locally on Apple Silicon

Use Corretto 21.0.12.1, Clojure CLI 1.12.6.1673, clj-kondo 2026.08.04,
Jolt 0.8.34, Node.js 22 with npm, Python 3.11+, Rust/Cargo 1.98.0, Xcode command line tools,
CMake and Homebrew OpenSSL 3. The code intelligence packager checks the exact
Java and clj-kondo versions. Run the commands below at the repository root.

The model bridge needs the public BAML fork. For a fresh checkout:

```sh
git clone --branch synapse-baml-0.26 --single-branch https://github.com/schneiderlin/baml.git .runtime/baml
git -C .runtime/baml checkout --detach e75eaacb4ebbdb4618cdd1411b4c6132b4a1e4bd
```

Set the fork path in each new shell. An existing checkout at the same revision
also works. Without this variable the scripts use `../baml`.

```sh
export SYNAPSE_BAML_FORK_ROOT="$PWD/.runtime/baml"
export RUSTUP_TOOLCHAIN=1.98.0
npm ci
npm audit
npm run assets
bash projects/my-agent-missionary/build-baml.sh
bash projects/my-agent-runner-macos/build-app.sh --desktop
```

The local build writes `My Agent Runner.app` and an ad hoc signed ZIP under
`projects/my-agent-runner-macos/dist/desktop/`. Leave `DEVELOPER_ID_APPLICATION`,
`DESKTOP_SOURCE` and `DESKTOP_PUBLIC_KEY` unset for a local build. Building does
not install the application. The installed app and this bundle share a bundle ID;
do not launch the bundle against an existing profile for an isolated test.
See the [isolated desktop probe](projects/my-agent-runner-macos/README.md#dual-mode-desktop-on-apple-silicon).
Desktop uses a local workspace by default. Standalone Runner starts without a
remote endpoint. Use Settings or `--server` to select one. Existing saved
servers remain available. Keep personal configuration outside the checkout.

### Incremental server libraries (experimental)

With the matching BAML SDK already generated, Babashka installed and a sibling
`../build-a-la-carte` checkout, run `bb server:libs` from the repository root.
It resolves the Desktop classpath with Clojure CLI, borrows Maven dependencies
and caches one deterministic JAR per local classpath directory. Inspect
`:rebuilt`, `:total-ms` and `:storage` on repeat runs. `bb server:libs:test`
checks edits, output recovery and classpath changes in a temporary directory.

The target owns `.runtime/carte/server-libs/`. Its `server/lib/` and
`server/jvm-libraries.txt` use the Desktop numbering. It does not build the AOT
`desktop.jar`, replace the release script or touch the running dev server.

## Develop and verify

After building the bridge and assets, run `npm run watch` in one terminal. Wait
for the Web build, then run `bash projects/my-agent-runner-macos/start-dev.sh`
in another. This uses `.runtime/my-agent-desktop/data` and builds the standalone
Runner dependencies on first launch. Use `npm run my-agent:style-assets:watch`
when changing StyleX recipes. Older project notes that refer to Synapse `bb`
tasks or devctl do not describe this standalone workflow.

```sh
bin/test-one project:my-agent-missionary ns:com.zihao.my-agent-missionary.candidate-product-test var:product-roundtrip
bin/test-one project:my-agent-missionary ns:com.zihao.my-agent-missionary.chatgpt-auth-test
bin/test-one project:my-agent-missionary ns:com.zihao.agent-model.chatgpt-responses-test
(cd components/my-agent-runner && jolt -M:test -m my-agent-runner.resources-test)
bash projects/my-agent-runner-macos/test-native.sh
```

Mac and Windows Desktop start with Datalevin. On first launch with SQLite data,
Desktop converts a private copy, reopens it and checks the history before switching.
It keeps the SQLite files untouched. If conversion fails, keep the whole profile
and resolve the error before retrying. Never copy a live database or a marker alone.
ChatGPT plan access is separate from My Agent login. Set `MY_AGENT_DESKTOP_SIWC=0`
to disable it. The ChatGPT tests use simulated credentials and responses.

### Keep a test JVM warm

With `../build-a-la-carte` checked out, run these from the repository root.
`bin/carte` uses the `my-agent-missionary` test classpath. It leaves the
Desktop and Shadow watch processes alone.

```sh
bin/carte daemon start
bin/carte test ns:com.zihao.agent-flow.window-delivery-test var:offscreen-revisit-resumes-until-the-baseline-is-evicted
bin/carte test ns:com.zihao.agent-flow.window-delivery-test
bin/carte status
bin/carte build desktop
bin/carte daemon stop
```

Tests execute on every request. Source edits reload local namespaces. Add
`--fresh` to replace the test JVM, or use `bin/test-one` above as an independent
check. `build desktop` uses the same [isolated app and cache](projects/my-agent-runner-macos/README.md)
as `bb desktop:app`. Restart after changing build scripts or `carte.edn`.
If a local supervisor runs `bin/carte daemon serve`, use it for start and stop.

### Inspect a local Datalevin store

With Babashka installed, run `bb my-agent:db --help` or `bb my-agent:db:test`.
`bb my-agent:db sessions 10` reads `.runtime/my-agent-desktop/data/local/server`.
Use `--data-dir DIR` to select the directory containing `data.mdb` for another
local instance. Use `session HANDLE`, `rounds HANDLE --turn 1`, `tools HANDLE
--name bash` or `schema round` after `bb my-agent:db` to narrow the output.
The command opens the source read-only, queries a temporary snapshot and removes
it on exit. Allow space for one copy. There is no remote or SQLite fallback.
Output may include private messages and tool results. Keep it out of the repo.

## License and source provenance

My Agent's own code uses the [MIT License](LICENSE). See [third-party notices](THIRD_PARTY_NOTICES.md)
for included sources, license terms and the notices assembled during packaging.

This is a source snapshot, not a mirror of the original repository history.
The baseline is Synapse `ca17c3ccc6d8ab2b1a951eff63ed00015e3d0494` with the
local ChatGPT model isolation fixes for Spaces and graph extraction. This checkout
replaces the original graph processing and region rendering, and removes the
external graph importer. Existing My Agent account files remain readable. The two
MIT-licensed UI dependencies are included as source with their licenses:

- [re-frame-component](https://github.com/schneiderlin/re-frame-component/tree/d4d1106e2fe081438843e1861cf1f18f59916a66) with a local change to render thread references through the shared reference chip
- [re-frame-playbook](https://github.com/schneiderlin/re-frame-playbook/tree/38a96fb3b83cfc06ee768d0cd3c2f56629579fde)

Windows packaging sources are included but have not been verified on Windows.
Review third-party notices, bundled assets, fixtures and service endpoints before
any public release.
