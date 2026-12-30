# My Agent Runner for macOS

This project packages the Jolt Runner runtime, the shared ClojureScript Runner
UI, a Cocoa/WebKit window, and a menu-bar item into one macOS application.

For an isolated Desktop server build, check out `../build-a-la-carte` and the
BAML fork (`../baml` or `SYNAPSE_BAML_FORK_ROOT`), put JDK 21 on PATH and
install the fork's Rust prerequisites (default toolchain 1.98.0). From the repository root run
`bb server:aot` for `.runtime/carte/out/aot/lib/desktop.jar`, `bb server:libs`
for the numbered classpath JARs in `.runtime/carte/out/libs`, or `bb server:jars`
for both plus the inventory in `.runtime/carte/out/jars`. The three targets share
one `.runtime/carte` cache. They do not change the app build or reuse the old
per-target workspaces. To populate only the cache, call `carte.runtime/build!`
with `(server-build/project work paths)` and a target key, omitting `:output`.
The AOT target uses the original ordered classpath, not the numbered JARs.
It recompiles the entire entry namespace and its dependencies on a cache miss.
Run `bb server:aot:test` to exercise recovery and source edits in a temporary directory.

Cargo checks both `baml_cli` and `bridge_java` with `--locked --release` in
`.runtime/carte/cargo` once per build that requests either artifact. Cargo owns
Rust dependency discovery. The first run can take several minutes even if the
fork already has a `target` directory. `:cargo-ms` is included in `:build-ms`
and in Desktop's `:evaluate` phase. The Cargo node reports fresh and compiled
artifact counts. A change to the bridge alone does not regenerate the SDK.
Carte tracks the CLI, relay sources and generator
configuration for SDK generation, and the generated SDK, Java bridge sources,
JDK and JSpecify for `javac`. AOT and Desktop share a patched and signed private
copy of the native library. Neither uses the dev SDK in `.runtime/baml-relay`.

After `npm ci`, run `bb server:cljs` to build the two Desktop browser releases
without BAML. Each `.runtime/carte/out/cljs/<build>` contains `main.js` and
`manifest.edn`. Pass `my-agent-web-rf2` or `my-agent-articles` to build just one
into `.runtime/carte/out/<build>`. Both forms reuse the same release rules.
Carte tracks the shared `:dev` classpath (excluding `resources/public`), project
and npm lock files, and the installed JS files Shadow resolved. For plain `.cljs`
under `src`, each release tracks the bodies Shadow resolved, including its cache
hits. The source index also checks file names and namespace declarations. Uncertain
declarations, `.clj`, `.cljc` and resources still use full content checks. Macros
that read unrelated `.cljs` files directly need explicit dependencies. A missing
source manifest forces rechecking. Shadow reports compile, optimize and flush
times under `:subbuild :metrics`. On a miss Shadow runs in a separate JVM with
its own persistent `.runtime/carte/shadow` cache, independent of the dev watcher.

Run `bb server:assets` after `npm run assets` with the fork's Cargo dependencies
available locally for offline license collection.
It assembles `public/`, `licenses/` and `BAML-LICENSE` in `.runtime/carte/out/assets`.
The notices script validates the JVM inventory and strips local paths from private
copies of the release bundles. Markdown-only edits rerun the article exporter,
not Shadow or the notices script. The npm and Cargo package caches are assumed
to match their lock files.

With those prerequisites, run `bb server:desktop` to assemble the complete macOS
arm64 server in `.runtime/carte/out/desktop`. It contains `server/` (including
`server.args`, JARs and assets) and `libbridge_java.dylib` alongside it, matching
the inputs consumed by `seal-desktop.sh`. Run this target directly; it resolves
the dependencies above without requiring their output directories. It does
not package the JRE, sign an app or change
the existing `build-app.sh --desktop` workflow. The report's `:self-ns` values
exclude child rules; `:total-ms` includes resolution and writing the output.

Run `bb desktop:app` from the repository root for a local, ad hoc signed
`.runtime/carte/out/app/My Agent Runner.app`. It reuses the Server graph and
caches the native host, Jolt core and kernel, Swift updater, Runner UI and
code intelligence worker with its shared jlink runtime. Signing runs on a
private copy. This target ignores release credentials and channel settings;
it does not make a ZIP, notarize, install or update `dist`. Use the no-window
probe below with the Carte app path and a disposable profile. Do not launch a
second copy against your live Desktop profile.

Desktop defaults to four active Carte jobs. Use `bb desktop:app --jobs 1` for
serial execution or `bb desktop:app --jobs 2` to reduce contention. Both modes
share the same cache. The native host, Jolt binaries, code intelligence, Swift
updater and Server can overlap. Jolt Core waits for the host libraries. Runner
UI waits for Server to avoid concurrent writes to Shadow's manifest cache.
Compare elapsed times on equivalent rebuilds: `:work-ns` sums overlapping work.

`bb desktop:app` prints phase times and the five slowest nodes to stderr. The
last successful build's [EDN](https://github.com/edn-format/edn) report is in
`.runtime/carte/desktop-profile.edn`. `:phases-ns` sums to `:total-ns`, from
entry into `-main` through output sync and snapshot persistence, excluding
printing and writing the report. `:other` covers remaining setup and bookkeeping.
Follow `:nodes` from `:target` through `:deps` to inspect rebuild reasons.
Hashing is already included in phase times. A fully verified build can still
hash new CAS objects or restore missing output files without rerunning rules.

Use the [root prerequisites](../../README.md#build-locally-on-apple-silicon), including Jolt 0.8.34.
After `npm ci` and `npm run assets`, build standalone Runner with:

```bash
projects/my-agent-runner-macos/build-app.sh
open "projects/my-agent-runner-macos/dist/My Agent Runner.app"
```

Verify the native window, Dock reopen, delegate forwarding, teardown lifecycle,
the Backspace guard over the WebView, and HTML snapshot lifecycle/rendering:

```bash
projects/my-agent-runner-macos/test-native.sh
```

Build, install to `~/Applications`, pin the app to the Dock, and open it:

```bash
bash projects/my-agent-runner-macos/install-app.sh
```

Pass `--no-open` or `--no-dock` when only installing the application bundle.
Updates refuse to replace a running Runner, stage the complete application next
to the installation, and restore the previous application if registration or
replacement fails. Runner data under Application Support is never replaced.

The build pins `webview/webview` 0.12.0 by commit. Jolt executables use its
signable image layout, and the completed development app is ad-hoc signed so
macOS services such as UserNotifications see one stable bundle identity. The
commands above build the standalone Runner, not the dual-mode Desktop.

Desktop starts locally on first launch. Standalone Runner waits for a server
address in Settings or `--server`. Saved remote profiles remain available.
Use `--data-dir` for separate settings. Pass `--preview` to exercise the native window and
menu-bar lifecycle without starting or locking the Runner runtime. Production
desktop state is stored under `~/Library/Application Support/My Agent Runner`,
separate from CLI and local-development identities.

## Run Desktop from source

Quit the installed Runner from the menu bar first. It shares a user-wide lock
with Desktop. From the repository root, use two terminals:

```bash
npm run watch
# In the second terminal, after the first Web build:
bash projects/my-agent-runner-macos/start-dev.sh
```

The first start needs the build prerequisites below and a matching BAML bridge.
It prepares missing native dependencies without installing an app. Jolt runs
the Runner source, starts a private JVM on loopback and opens the local workspace
on first use. Restart after Runner, Server or embedded settings changes.
The Web watch handles chat UI edits and stays up when Desktop stops.

In local mode, Settings → This Mac → Allow access through Portal registers
My Agent with the current user's FrameProbePortal directory. The default is off.
Only authorize your own devices in Portal: each gets a separate session as the
local owner. Turning access off revokes those sessions and removes the loopback
registration, but does not delete device grants in Portal. The registration file
contains a secret. Never share it or reuse port 3468 for another service.

With `data/local/tailnet.edn` configured or Portal access enabled, `tailnet-web.py`
under Python 3.9+ checks the phone release on startup and after 30 seconds
without changes to the watched bundle, translations, HTML or styles. CSS-only
edits reuse the compiled bundle. Look for `Tailnet web ready:` in the Desktop
log. A failed build leaves the previous release available; fix the source or
restart Desktop to retry. The first build needs to finish before phone access.

Reload an older phone tab once to pick up version notifications. The new page
offers an update while reading and checks again on foreground. It waits for
unfinished replies and Learn questions. Only fingerprinted assets have a long
private cache lifetime. There is no service worker or offline cold start.

The development profile lives in `.runtime/my-agent-desktop/data/` and survives
restarts. No data is imported from Application Support or `my-agent-missionary`.
In a local Datalevin development session, connect ChatGPT in Settings → AI model services.
Each account has its own models. Connections persist in `data/local/chatgpt/credentials.json`.
Set `MY_AGENT_DESKTOP_SIWC=0` to start without loading them. Packaged builds remain gated
until the live authorization and inference checks are complete.

### Local signed components (Datalevin devctl only)

Use **MA → 本机组件…** to manage Code Intelligence and, in local mode,
semantic search. The development source is a directory, not a network service.
It does not authorize application updates. Only the developer prepares the
source. Keep a dedicated RSA 3072+ private PEM outside the checkout and runtime,
readable only by the owner. Never use a release signing key for this.

From the repository root, set `VERSION` to the Runner version in `version.clj`,
`KEY` to that PEM and `BUNDLE` to a directory containing only the signed
`embedding-worker`, `model.onnx` and `tokenizer.json`. Build the worker with
Python 3.12, `projects/my-agent-missionary/embedding-requirements.txt` and
PyInstaller `--onefile --collect-all onnxruntime --name embedding-worker` on
`projects/my-agent-missionary/embedding_worker.py`. Use the pinned Granite
311M R2 files whose hashes the worker checks. With the standalone app built:

```bash
p=projects/my-agent-runner-macos
r="$PWD/.runtime/my-agent-desktop"
python3 -I "$p/dev-components.py" "$r" "$VERSION" prepare "$KEY" \
  "$p/dist/My Agent Runner.app/Contents/Resources/intelligence" "$BUNDLE"
```

Restart Desktop when idle. Leave `DESKTOP_SOURCE` and `DESKTOP_PUBLIC_KEY`
unset for local files. The signed inventory expires after 14 days. Renew with
`python3 -I "$p/dev-components.py" "$r" "$VERSION" renew "$KEY"`, then select
**安装或更新语义搜索…** to refresh the Server's signed offline copy. Renewal
only extends the verified inventory; changed files require a fresh `prepare`.
Uninstall removes installed files, not the source. The Server owns deletion
of the derived embedding index. The app's original bundled JRE stays intact.

## Dual-mode Desktop on Apple Silicon

Use the pinned Corretto 21, Clojure, clj-kondo, Jolt, Homebrew OpenSSL 3,
Python 3.11+, Xcode and the workspace JS dependencies. Prepare the matching
arm64 relay with `bash projects/my-agent-missionary/build-baml.sh` when missing
or stale. From the repository root:

```bash
p=projects/my-agent-runner-macos
bash "$p/build-app.sh" --desktop
app="$p/dist/desktop/My Agent Runner.app"
codesign --verify --deep --strict "$app"
```

This builds isolated Web releases and AOT classes, shares the code intelligence
JRE, and includes the BAML bridge in Frameworks. No system Java or dev server
is needed at runtime. The default build makes an ad hoc ZIP with updates off.
Do not distribute it or remove quarantine. `install-app.sh` builds the standalone
Runner and would replace Desktop. Quit the old app before copying the complete
notarized bundle into a writable Applications directory. Both use the same
identity, data root and single-instance lock. For a no-window smoke test use a
fresh private directory, never a real profile:

```bash
trial=$(mktemp -d)
touch "$trial/desktop-update-probe.marker"
"$app/Contents/MacOS/my-agent-runner" --data-dir "$trial" --desktop-update-probe
```

### Signed channel

Set `DEVELOPER_ID_APPLICATION` to the full Developer ID Application identity,
`DESKTOP_SOURCE` to the dedicated macOS HTTPS `…/manifest.json` URL and
`DESKTOP_PUBLIC_KEY` to a PEM public key (RSA 3072+). Rebuild with `--desktop`.
Keep the matching private PEM outside the checkout, app and web root. For local
tests only, omit the Developer ID and set `DESKTOP_ISOLATED=1` with a disposable
key pair and `http://127.0.0.1:PORT/manifest.json`. Never ship this channel.

```bash
# Sends the signed app to Apple. Use an approved Keychain notary profile.
python3 "$p/desktop-release.py" notarize "$app" "$NOTARY_PROFILE"
# The remaining commands only write the local release directory.
python3 "$p/desktop-release.py" release "$app" "$SIGNING_KEY" "$OUTPUT"
python3 "$p/desktop-release.py" renew "$app" "$SIGNING_KEY" "$OUTPUT"
python3 "$p/desktop-release.py" withdraw "$app" "$SIGNING_KEY" "$OUTPUT" "$VERSION"
```

Retain the signed history, use one signer at a time and never reuse versions.
Upload the immutable ZIP first, then atomically replace the uncached manifest.
Renew before 14 days. The client rejects redirects, expired feeds and changed
signing identities. A stale, still-valid signature can be replayed until expiry.
The helper needs space beside the app for the expanded bundle and a private
trial copy of local Server data. It probes that copy, checks the offer again,
then swaps directories atomically. The previous app is kept as
`.MyAgentDesktop.previous.app`. Never restore old data after the new app writes.
After a hard interruption a private `.desktop-<UUID>` staging directory can
remain; keep it private and inspect it before removing it with Desktop stopped.

## Local music library

The Desktop Workspace **Music** command reads a device-local library from
`<desktop-data-dir>/music/` (under `--data-dir` when overridden). Put original
MP3 files in `music/tracks/`, optionally in subfolders. Ask a local Agent to
create `music/library.sqlite` with the following contract and register the files:

```sql
CREATE TABLE IF NOT EXISTS tracks (
  id INTEGER PRIMARY KEY,
  relative_path TEXT NOT NULL UNIQUE,
  title TEXT NOT NULL,
  artist TEXT,
  album TEXT
);

INSERT INTO tracks (relative_path, title, artist, album)
VALUES ('Artist/Album/01 - Example.mp3', 'Example', 'Artist', 'Album')
ON CONFLICT (relative_path) DO UPDATE SET
  title = excluded.title, artist = excluded.artist, album = excluded.album;
```

Paths are relative to `music/tracks/`, not `music/`. Re-index with an upsert so
track IDs survive metadata edits. The Runner does not scan folders, write to the
index, or upload audio. Open **Music** from `⌘K` in the macOS app, then use
**Refresh** after the Agent updates the index. Missing or out-of-library files
remain listed but cannot be played.

Selecting a track starts a queue from that position in the current list. The
Runner skips unavailable later tracks and stops at the end; refreshing or
closing the panel does not replace the running queue. While macOS routes media
controls to My Agent Runner, AirPods and system media controls can pause and
resume playback without the panel open.

Select **Audius** in the Music panel to search by track or artist and play
publicly streamable songs without an account. Search goes directly to Audius;
the macOS Runner streams the selected track one at a time with no offline
downloads or additions to the local SQLite library.

Select **Radio** to listen to Radio Swiss Jazz or KEXP without an account.
The Runner opens the stations' official live streams directly. Pausing closes
the stream and playing again rejoins the live broadcast rather than seeking.
