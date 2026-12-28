# My Agent Runner — native runtime and JSON v2 transport

Jolt execution storage and machine capabilities composed into a local runtime,
CLI, and macOS/Windows desktop host, with device authorization and outbound HTTPS/WSS
transport. This is the Runner half only: Server implementation, account
configuration and agent wiring are separate. These modules never advance an
agent loop or execute on the Server.

## Dual-mode Desktop development

Use the existing desktop build for the native libraries and Runner UI and the
existing Web watch for the Missionary assets. In the environment of the desktop
executable, set `MY_AGENT_DESKTOP_PROJECT` to the absolute path of
`projects/my-agent-missionary` and `MY_AGENT_DESKTOP_CLASSPATH` to the output of
`clojure -Spath -M:baml` run **in that directory**. Desktop starts Java there
using `JAVA_HOME` or `PATH`. Only `:asset-roots` comes from `config.dev.edn`.
Without these variables the standalone Runner keeps its remote-only behavior.

Pass `--data-dir` with a fresh private directory for development. Exit any
running Runner first: the process lock is machine-user scoped. The initial
workspace is local unless a saved Server or `--server` selects a remote one.
Use Current machine → Open Runner settings to change workspaces. Local data is
under `local/`; the JVM is stopped before connecting to a remote Server. Do not
point this directory at a devctl Server database. Desktop development builds
do not use the standalone Runner updater.

## Contract

### Windows Native workspaces (opt-in, no isolation)

Start the Windows Runner with `MY_AGENT_WINDOWS_NATIVE=1` only on a trusted host.
This enables the capability, not a Space grant. The Host's `:grant-compute`
command uses `:machine "windows-native:<runner-id>"`, the target `:space` and
a positive `:quota` under the device owner's account. Set quota to zero to revoke
future calls. There is no browser setup flow yet. A plain Runner ID cannot opt in.

Each Thread starts in an empty directory beside the device ledger. The directory
does not restrict access to other files, credentials, processes or the network.
Desktop apps use the Runner's Windows login session. Sleep keeps the directory;
destroy stops the Thread's managed processes and removes that directory. Leave
the Runner online and opted in until pending cleanup completes.

### DeepSeek Harness (opt-in, text only)

Enable `:dsh` in `:external-runtimes` (e.g. `:external-runtimes #{:dsh}`) in the Missionary
host config. Start
the Runner with `MY_AGENT_DSH_ARGV` set to a JSON array containing the local DSH
launcher followed by `--profile`, `headless`, `--patch`, and the absolute path
to `dsh/stream-bridge.patch.yml` in this brick. The DSH launcher and bridge are
not bundled with the Runner. Configure the model credentials in the Runner's
environment; the stock DSH headless profile expects `DEEPSEEK_API_KEY` for its
default `deepseek-official` route. Do not put the key in the argv array.

For OpenCode Go, set `OPENCODE_GO_API_KEY` in the Runner environment and select
`opencode-go` / `deepseek-v4.1-flash` in DSH's headless profile. Use the
`openai-completions` adapter with base URL
`https://opencode.ai/inference/go/openai/v1`, `apiKeyEnv: OPENCODE_GO_API_KEY`,
and an explicit model entry. OpenCode Go expects a client user agent and a
stable `x-opencode-session` per conversation. If your DSH adapter does not send
a session header, configure one in the provider headers for single-session
testing. Do not share that fixed header across conversations in normal use.

For the preset picker, also configure `MY_AGENT_DSH_PRESET_ARGV` as a JSON array
with the DSH launcher, `--profile web --no-open --host 127.0.0.1 --port 0`, and
`--patch` pointing to `dsh/preset-bridge.patch.yml`. Apply the Runner's provider
configuration to this composition too. The picker lists the presets loaded by
that profile, and Threads with a preset run under that profile's permissions.

Preset Threads accept image attachments when the current DSH model declares
image input. The Runner queries the bound DSH session when chat opens and
MyAgent checks again on send. DSH stores the images through its attachment
service. The legacy headless path and Steer accept text only.

### Permission default for DSH Threads

Both DSH commands run the Thread with the `danger-full-access` permission preset:
`DSH_PERMISSION_MODE=danger-full-access` reaches the child environment, which
DSH's base composition reads into `sandbox-policy.mode` and into the approval
policy (`danger-full-access` ⇒ `never`, anything else ⇒ `ask`), so a fresh
Session pins that preset. The headless command passes the same name through
`--permission-mode`; the web profile has no such flag, so the environment is the
only lever there. Set `MY_AGENT_DSH_PERMISSION_MODE` on the Runner to a different
preset name to narrow it. Under `never` an approval-gated action fails closed
immediately instead of prompting: a Thread whose workdir does not cover the
target keeps its sandbox denial instead of hanging on a question no client can
answer (the preset bridge has no approval channel).

The Runner passes prompts on stdin and only forwards bridge items. Threads
without a preset still use the legacy headless command under the same preset. The Server persists
committed items only, and projects temporary token previews via the usual
chat flow. Tool calls from the primary Harness session are shown while running;
the matching result settles and persists the same card. Arguments and results
are text previews, each capped at 16,384 UTF-16 code units plus a truncation
marker. Recoverable turns journal final items, usage, and completion in the
Runner ledger. MyAgent resumes polling from its durable cursor after reconnect.
Live previews and automatic titles are best effort. Cancel
stops the DSH subprocess tree for the matching Thread and execution. The Runner
reports cancellation after the process exits, so the Server can discard its
uncommitted preview and the next Send can resume the same DSH session. Steer
targets the current execution through a private loopback listener. DSH consumes
it on the next step of that turn; only a committed steer is shown in chat. It
does not interrupt a model stream or start another turn.

The current channel is v2-only. Runner and Server must be upgraded together;
v1 is rejected explicitly and its ledger is not migrated. The canonical
[Runner v2 decision](../../docs/decisions/missionary-runner-v2.md) documents
ownership, complete wire examples and the remaining authenticated host wiring.

`my-agent-runner.execution-records` exposes native SQLite operations below.
The runtime serializes admission through the shared `runner.execution.core`;
call `runtime/handle!` to execute, poll, upload or ACK rather than directly manipulating
the ledger.

| Function | Meaning |
| --- | --- |
| `open path runner-id` / `close! store` | One database is bound to one stable Runner ID; do not share handles or databases between Runner processes. |
| `lookup store key` | Return the original request and current response, or nil. |
| `accept! store key request` | Commit acceptance before the runtime starts a worker. |
| `store-result! store key result` | Persist a running execution's full structured result; existing results cannot be replaced. |
| `pending-results store` | Inspection snapshot of all completed, unacknowledged executions; repeat reads do not consume them. |
| `acknowledge! store key` | Clear a completed result and persist delivered state while retaining request identity. |
| `fail-incomplete! store result` | Startup-only conversion of running executions into a durable interrupted failure. |

Execution keys are stable JSON arrays, normally `[session, turn, round, tool-id]`.
Requests and results are structured machine maps serialized as UTF-8 EDN BLOBs.
The separate v2 path is `execution-ledgers-v2/<runner-id-sha256>.sqlite`. Equal key/request
duplicates never rerun; changed requests conflict even after ACK. Poll is
read-only. The Server owns polling, upload scheduling and durable receipt before ACK.

Ledger schema version 1 replaces the original TEXT EDN columns with BLOB
columns. Version 2 adds `result_wire_bytes`, the UTF-8 length of the complete
result JSON, and backfills completed records from EDN. Upgrades from version 0
or 1 run in one SQLite transaction. ACK clears both body and size. Legacy EDN truncated
by embedded NUL bytes cannot be reconstructed, so an undelivered corrupt record
becomes a durable non-retryable `execution_record_corrupted` failure. The
migration rolls back in full on any other error.

On startup, the runtime acquires the fixed user-wide process lock,
opens the database, and calls `fail-incomplete!` **before accepting/executing new
calls**. Recovery produces an `execution_interrupted` failure explaining that side
effects may already have occurred. There is no retry of tool execution, process
adoption, or side-effect inspection. The nonblocking OS lock is always at
`~/.my-agent-runner/runner.lock`, independent of Runner ID and data directory.
It remains held until shutdown/crash and is not inherited by child commands.

Operations on a handle are serialized. Acceptance, completion and ACK return
only after SQLite commit with `synchronous=FULL`. Opening or initializing the
database before workers exist returns a classified desktop startup failure so
the user can retry without deleting data. SQLite errors after runtime startup
terminate the process with exit code 1; there is no storage retry, in-memory
fallback, or pause-and-resume mode. Fatal errors use POSIX `_exit` / Windows
`ExitProcess`, bypassing normal cleanup hooks rather than risking a hook waiting
for the failing worker/transaction. Invalid API transitions throw without
committing.

ACKed records retain request identity indefinitely; only result bodies are
cleared. There is currently no tombstone retention policy. Logical deletion allows SQLite to reuse space; it is
not a secure-erasure guarantee or a promise to shrink the database file. Live
OS processes and output buffers are not owned by this module and must not be
cleared by ACK.

## Local capabilities (1B)

| Namespace | Public operations |
| --- | --- |
| `files` | `read-file`, `write-file!`, `edit!`, `read-image`; `edit!` requires one exact match unless replace-all is requested and returns change counts, never file content; explicit workdir, absolute paths and `..` remain allowed. Directory listing and content search are the shell's job. |
| `local-context` | `agents-md`, `available-skills`, `read-context-file`; return data, never build prompts or store inclusion settings. |
| `directories` | `open-config`, `directories`, `add!`, `remove!`; absolute directory choices in an atomically replaced local EDN file, initially empty. Removing a choice does not delete files. |
| `processes` | `runtime`, `start!`, `read-process`, `kill!`, `stop-work!`, `shutdown!`; owned shell groups and bounded merged stdout/stderr. |

All namespaces are prefixed `my-agent-runner`. These are in-process module
interfaces, not a second direct-execution route from the Server. `runtime`
commits acceptance before execution and stores each returned result. `tools`
wraps raw file/search output and process snapshots; model-visible text is
bounded, while shell identity/offset/drop metadata remains structured.
`protocol` maps v2 calls to existing machine tools. Results remain structured
machine data; the Server owns model/frontend conversion.
`view_media` and `render_media` return image bytes on the wire; the Server owns
media storage. `render_media` shows the preview in chat without sending pixels
to the model. The Server handles `view_media` with `path: "asset:<id>"` to
reopen the original image. `render_media` renders a local `.html` file to PNG through the
desktop host's hidden WebView (`desktop_render_html_snapshot`, registered in
`tools/html-snapshot-renderer*`); headless hosts answer the ordinary
unsupported-tool failure.

`apply_patch` takes `{"patch":"*** Begin Patch\n…\n*** End Patch"}`. It supports
add/update/delete and moves, using the effective thread workdir for relative
paths. It validates syntax for the whole patch before executing file operations
in order; those ordinary workspace operations are not a multi-file transaction.

`read_memory` and `edit_memory` use `<runtime-data-dir>/router-memory/<session-id>.md`,
independent of the thread's effective workdir. The Runner uses only the session
ID on the admitted request and rejects path or ID arguments in the tool call.
Memory IDs are lowercase ASCII letters, digits, `_` and `-` (1–128 characters;
no Windows device names). The memory directory and file must not be symlinks.

- `read_memory` takes optional zero-based `offset` and `limit` in lines (up to
  2,000 lines); a missing file returns empty text without creating anything.
  The standard tool-return byte limit still applies to the selected lines.
- `edit_memory` takes either `{patch}` or `{old_string, new_string, replace_all?}`.
  A patch must contain one Add or Update File section targeting exactly
  `memory.md`, with no move or delete. Add is only for missing memory. The
  old/new form follows `edit_file` matching rules, except an empty `old_string`
  initializes missing memory. The Markdown file is UTF-8 and limited to 1 MiB.
  The Runner serializes memory read-modify-write operations and replaces the
  file atomically after the whole edit succeeds. This is not a filesystem
  sandbox for other tools or processes with the user's local permissions.

Shell start requests contain `:command`, `:workdir`, `:thread-id`, optional
`:turn-id`, local `:env` overrides and `:wait-ms` (default 10000, capped at 60000).
Waiting never kills the group. Snapshots contain `:id`, `:status`, `:output`,
`:offset`, `:dropped-before` and exit/signal information. Read requests contain
the process `:id`, owning `:thread-id` and explicit byte `:offset`; repeated
reads do not advance an internal cursor. stdout/stderr are concurrently drained
into one bounded buffer, with no promised ordering between the two streams.
UTF-8 characters are not split at read/retention boundaries. A shell that exits
while its background descendants remain does not make the group terminal.

`stop-work!` remains a low-level local capability, not a Server transport operation.
Stopping the Server loop **does not** call it, cancel accepted tools, or kill
background processes. `shutdown!` rejects new starts, terminates managed
groups and waits for terminal snapshots. The CLI installs a shutdown hook
that invokes runtime cleanup and saves in-flight results before closing SQLite,
without waiting for network ACK. No process/cursor adoption or buffered-output recovery is
attempted after a crash. ACK cleanup in 1A cannot remove these process records.

POSIX dependencies: `rg` for search; `bash`, `ps`, and either `setsid` or `python3` for
shell groups. Like the current supervisor, the Python fallback only calls
`setsid` then immediately execs bash; it is not a supervisor, service, or Python
implementation of Runner management. Unlike the old fallback, missing both
isolation launchers fails the shell call rather than running an unsafe shared
group. libc provides group inspection/signalling; TERM escalates to KILL.
Escaping a group deliberately (e.g. a child calling `setsid`) is not sandboxed.
This existing-host dependency strategy is not a clean-machine distribution
solution or a claim that Jolt's process API itself supports session creation.

### Shell tool environment

Each new shell call resolves its own environment against the call's workdir:
`mise env -C WORKDIR --json`, without shell evaluation or login profile loading.
The explicit `MISE_BIN` path wins, then `mise` on the Runner-inherited `PATH`,
then `$HOME/.local/bin/mise` on POSIX. Windows uses only the first two sources;
no unverified user-relative Windows location is invented. If no executable is
available, the inherited environment is retained. An invalid explicit path,
mise failure, malformed output, or resolution timeout fails the shell call before
the requested command starts.

Resolution sets `MISE_AUTO_INSTALL=0` and `MISE_NOT_FOUND_AUTO_INSTALL=0`; it does
not trust configuration, install tools, or update dependencies. The merge order
is Runner inherited environment < mise values < per-call `:env`. Mise's complete
`PATH` is not prepended with the old path. A POSIX home-fallback mise directory
is appended only when necessary to make `mise` itself callable. Windows variable
names are case-insensitive throughout. Snapshots are not cached, persisted, or
logged; errors never include resolver stdout/stderr or environment values.
POSIX uses ordinary non-login, non-interactive `bash -c`; descendants inherit the
same snapshot. Windows passes it directly to the existing native shell/Job Object
launcher, including the resolver launch under the process-launch lock.

On macOS arm64 / Jolt 0.8.23, 30 same-process `true` shell calls measured 64.5ms
median (52.6–282.4ms) with mise versus 52.9ms (41.3–72.8ms) with resolution
bypassed, approximately 11.6ms median overhead. This is local development
measurement, not a cross-platform performance guarantee.

Directory configuration is read from disk on each operation. Cross-process CLI
mutations use a short OS lock around read/atomic-replace; runtime advertisements
poll the file (default 1 second), without a local listening port.
Context discovery preserves existing repo/home
skill root precedence and the simple scalar frontmatter reader; it is not a full
YAML parser. Skills and AGENTS.md are not snapshotted.

## Windows x64

Local tools run natively, without WSL/Git Bash/Python. Windows 10+ is the
implementation target; verified on Windows 11 build 26200 x64 / Jolt 0.8.23.
The shell selection/exit/encoding/containment contract is canonical in
[Windows machine-tool semantics](../../docs/decisions/my-agent-baml-server-runner.md#windows-machine-tool-semantics).

- Automatic shell choice: `pwsh` on PATH → Windows PowerShell → `cmd`.
  PowerShell/cmd also resolve under SystemRoot when not on PATH.
  Set `MY_AGENT_RUNNER_SHELL` to `pwsh`, `powershell`, or `cmd` to pin a family;
  missing/invalid explicit choices fail without changing language underneath.
- `bash` / `bash_status` / `bash_kill` remain the wire names. They do **not**
  mean POSIX syntax on Windows. PowerShell uses `$env:VAR` and `;`; cmd uses
  `%VAR%` and `&`/`&&`. Each call is a fresh shell, with closed stdin.
- Actual shell family/path appear in shell result text. Optional
  `context_result.shell_instructions` informs the matching Server's frozen
  model prompt before the first command. Deploy that Server update too.
- Job Objects own the whole child tree, including children outliving the root.
  Explicit kill is forceful `terminate-job`, not SIGTERM. Kill-on-close also
  cleans jobs after a forced Runner termination. Console close/logoff and
  Ctrl+C are **not** guaranteed orderly Jolt exits; missing durable results
  follow the existing restart-failure rule.
- Windows locks use `LockFileEx`, never stale-file/PID probing. Credentials use
  protected owner-only DACLs; POSIX permissions remain unchanged elsewhere.
- Search still requires `rg.exe`; missing rg fails search only. No automatic
  installation or bundling is introduced.

Native builds explicitly load system `winsqlite3.dll`. This avoids Jolt 0.8.23's
native-boot bug where a missing first DLL candidate aborts before trying the
next candidate. macOS/Linux library selection is inherited unchanged from db.
**The production executable still requires OpenSSL DLLs on the host**
(`libcrypto-3-x64.dll` and `libssl-3-x64.dll` as the first dependency candidates).
Validation used existing pgAdmin 4 runtime DLLs on a child process's PATH,
not renamed system libraries or a global PATH change. No DLLs are shipped here.
Clean-machine OpenSSL distribution/trust, real HTTPS/WSS with the matching
Server, Windows 10/ARM64, enterprise policy, console-event behavior and network
filesystems remain separate verification/distribution risks. This is not a
dependency-free Windows installer or a full end-to-end authorization claim.

From this component, with Jolt 0.8.23 and the OpenSSL DLL directory already on
the invoking process's PATH:

```powershell
jolt -M:test -m my-agent-runner.windows-test
jolt -A:test build -m my-agent-runner.windows-test -o windows-test.exe
.\test\run-windows-native.ps1 -Binary .\windows-test.exe
jolt build -m my-agent-runner.cli -o runner.exe
.\runner.exe directories list
```

The Windows suite reuses shared file/directory/context/search cases and adds
real shell dialects, Unicode/spaced paths, CRLF edits, environment/EOF/exit
codes, output retention/offsets, ownership/scoped cleanup, descendants after
root exit, protected credentials and durable result replay/shutdown. pwsh cases
run when installed; Windows PowerShell and cmd cases are required. Validated
with Windows PowerShell 5.1: 13 tests / 101 assertions, approximately 12 seconds.
The tool-environment fixture also runs through the native harness. No model or
live Server is required.

`run-windows-native.ps1` runs that suite plus independent native processes:
singleton exclusion across IDs/data dirs, lock-before-login, orderly-hook and
forced-exit child cleanup, lock reacquisition, fatal SQLite exit code 1 without
hooks, and four concurrent CLI directory mutations. Approximately 15 seconds,
excluding builds; keep this explicit integration harness out of fast defaults.
Validated with Jolt 0.8.23 on Windows 11 build 26200 x64: the native suite and
lifecycle harness pass (approximately 18.5 seconds excluding build). Production
CLI builds to a native PE executable and directory commands execute successfully. The Server prompt regression is added to
`server_agent_frozen_prompt_and_persisted_skill_scope`; it still requires the
fork-owned BAML toolchain to run and was not executed on this Windows host.

## Runtime and CLI

From this directory:

```bash
jolt -m my-agent-runner.cli directories add /absolute/repo
jolt -m my-agent-runner.cli directories list
jolt -m my-agent-runner.cli directories remove /absolute/repo
# First run prints the Server's authorization URL and one-time user code.
jolt -m my-agent-runner.cli run --server https://agent.example.com
# Explicit reauthorization preserves the saved Runner ID.
jolt -m my-agent-runner.cli login --server https://agent.example.com
# Build the same entry as a native executable, without the test alias.
jolt build -m my-agent-runner.cli -o /path/to/runner
```

All commands accept `--data-dir DIR` (default `~/.my-agent-runner`). Directory
commands work while the runtime is running; removing a choice never deletes
files or constrains existing Thread workdirs. `run --server URL` uses saved
credentials or performs device authorization, then starts the local runtime and
reconnect worker. `run` acquires the fixed user lock before authorization too;
a second run cannot register another ID or overwrite the active credentials.
No manually configured token or Runner ID is required.
`login` always performs device authorization, sending the saved Runner ID when
present. Credentials are separate from Codex/model authorization.

`credentials.json` stores the Server origin, Runner ID and token in the data
directory (0700), atomically replaced via a 0600 temporary file. Loading also
restricts permissions; credential-file/directory symlinks are rejected. This is
permission protection, not encryption or secure erasure. Tokens and raw HTTP/WS
errors/bodies are never logged. Use a separate data directory for a different
Server; existing execution identities must not be rebound to another identity.
Reauthorization updates credentials for the next `run`; it does not silently
restart a running Runner or kill its tools. After rejection, stop/restart Runner
explicitly when safe. The CLI has no execute-command or fake-Server option.

Only HTTPS origins are accepted remotely. Plain HTTP (and its derived WS URL)
is allowed solely for explicit loopback development (`localhost`, `127.0.0.1`,
`[::1]`). Paths, userinfo and query strings are not accepted in `--server`.

## macOS desktop app

[`projects/my-agent-runner-macos`](../../projects/my-agent-runner-macos) packages
this runtime with the shared ClojureScript/re-frame2 Runner UI, WebView, and a
native Cocoa menu-bar/window bridge. It opens browser device authorization,
shows connection/reconnect/upgrade state, and manages the same persisted starting
folders as the CLI. Closing the window hides it while the Runner continues;
the menu-bar item restores the window or performs orderly Quit.

Desktop connection settings save multiple Server/account pairs and activate only
one. Saved selection preserves each pair's token, Runner ID and execution ledger;
Add account performs independent device authorization without revoking other
accounts. The Server must return stable account IDs and support `known_runner_ids`
on device start to reuse an already-saved account's Runner ID.

Switching is blocked by running tools/background shells, but not by completed
unACKed results. Those remain in the old ledger and are delivered on return.
Sign out is different: it waits for an idle, fully delivered identity, revokes
only that credential and removes it from the saved list. Folders are shared.
Workspace entry uses explicit browser session confirmation; the local settings
page replaces the previous account's page until the target handoff completes.

`settings.json` V2 stores non-secret Server/account metadata and selection.
Credentials live at `servers/<origin-hash>/accounts/<account-id-hash>/credentials.json`
with the existing owner-only permissions and atomic replacement. Execution
ledgers live under `servers/<origin-hash>/runtime/execution-ledgers/<runner-id-hash>.sqlite`.
The `new` account directory is a credential-free authorization staging location.
Old single-account desktop credentials/ledgers are not imported or deleted;
users log in again. CLI credential layout and behavior remain unchanged.

The desktop app defaults to the production Server. Its `--preview` mode renders
the connected desktop shell without acquiring the user-wide Runner lock, for
native host development. The generated `.app` is currently an unsigned
development artifact; external distribution still requires Developer ID
signing, notarization, packaging, update strategy, and clean-machine validation.

## Windows desktop app

[`projects/my-agent-runner-windows`](../../projects/my-agent-runner-windows)
packages the same desktop host/runtime/UI with WebView2 and a Win32 shell DLL.
It provides native folder dialogs, clipboard, tray Open/Quit, close-to-hide,
Explorer tray recovery and per-monitor DPI awareness in one console-free Jolt
process. Data and logs use `%LOCALAPPDATA%\My Agent Runner` and its `Logs`
subdirectory. See the project README for the PowerShell build, explicit preview
verification harness, dependencies, portable package and signing/installer gaps.

In-process composition entry points:

- `runtime/start! {:data-dir ... :runner-id ...}` starts storage, process
  management and the directory observer; `stop!` performs cleanup.
- `handle! rt {:op :execute :key [...] :request {:session-id ... :workdir ... :call ...}}`
  accepts durably before starting a worker. `:poll` and `:ack` need only the key.
  A different request for a retained key conflicts; poll never starts work.
  There is no Turn cancellation/admission marker or settlement API.
- `set-transport! rt nil` disconnects without killing tools. A connected
  `{:send-directories! fn}` supplies a bounded announcement callback. Each
  connection sends the current directory list, even unchanged. Tool RPC replies
  are sent by the connection dispatcher, not by a runtime delivery worker.
- `local-context` reads preparation data without execution records or snapshots.

## Local structured logs

`my-agent-runner.logging/log!` is the only Runner core diagnostic sink. It emits
one closed-schema JSON object per line to stderr. The default `:standard` level
keeps errors and connection/reconnection lifecycle. `:detailed` additionally
emits transport phase metadata. Existing legacy log event schemas remain
available, but v2 has no proactive Tool Result redelivery worker.
Switch a running process with `(my-agent-runner.logging/set-level! :detailed)`;
CLI startup also accepts `--log-level standard|detailed`, and
`MY_AGENT_RUNNER_LOG_LEVEL` selects the initial level. Event and field allowlists
reject Tool Result payloads, tokens, paths, file contents, arbitrary maps,
exception messages, and raw stack traces. Startup diagnostics preserve at most
24 validated class/method/file/line frame records.

The desktop persists this as one installation-wide setting. Both the
Server-rendered Current machine panel and the local fallback Settings page can
switch it immediately; Current machine also links back to the local Settings
page for connection and recovery work.

Requests/results in SQLite are EDN BLOBs at this local composition boundary.
Delivery uses persisted raw machine results without rereading process
output. Server delivery owns polling and ACK retries; no result retry deadline
or attempt count is stored by the native Runner.

## Protocol 2

- Device POST `/api/runner/device/start` uses optional `runner_id`; polling
  `/api/runner/device/poll` handles 202 `authorization_pending` until expiry,
  then saves the 200 `{runner_id,token}` response. Redirects are not followed.
- WS `/api/runner/ws` authenticates with `Authorization: Bearer TOKEN`; sends
  `hello` with protocol 2, the shipped version, name and directories, then
  requires `welcome` protocol 2. Admission is on protocol alone; the version is
  reported so a stale Runner can be told apart from a rejected one.
  No adverts or request handling occur before welcome. Old versions receive
  `runner_upgrade_required`; no v1 compatibility route exists.
- Requests are `{kind:"request",request_id,op,execution_key,request}` and
  replies are `{kind:"reply",request_id,response}`. Network attempts get fresh
  IDs; execution keys remain stable across reconnects. Discrete `execute`,
  `poll`, `ack` return missing/running/completed/delivered or rejected.
- Each `hello` offers `http_result_upload`. If `welcome` accepts it and supplies
  `inline_result_max_bytes`, larger results return `result-available` with `size`
  on execute/poll. Otherwise delivery stays inline. `upload` with `query.upload_id`
  starts an authenticated PUT to `/api/runner/results/<upload_id>` and returns
  `uploading`. While that key uploads, the same ID returns `uploading`, another
  returns `busy`. The transfer survives control-channel disconnects.
- A completed response contains the full raw machine `result`: kind, output or
  message, image and Shell process information. The optional `diff` field is
  currently unused: edit results are a short summary and carry no file content.
  Images retain
  `{name,media_type,data_base64}`, PNG/JPEG/GIF/WebP, nonempty and at most 10 MiB.
  Server persists the complete result before ACK; Runner then clears its result
  body. No proactive result sends or delivery timer run on the Runner.
- `directories` announces name/paths on changes and every connection. Read-only
  `ping`, `context`, `resources` use the same request/reply IDs and never enter
  the ledger. Context supplies root AGENTS.md and skill metadata; resources
  reads current bodies by explicit catalogue `paths`. There is no chat-input
  parsing, automatic query retry or advertised file-name completion.

The socket receive callback only parses/enqueues text (4 MiB message limit,
128-message queue); an off-reader dispatcher handles requests, and runtime
workers do tool work. A single bounded queue/writer serializes all application
writes; send callbacks fail within 5 seconds, including queue waits. Execution
and saved results survive any connection failure. An idle peer is reconnected after
90 seconds without a message, so the Server should send periodic pings. No
connection loss or rejection stops tools. Connection attempts return explicit
retry, rejection or stop outcomes; logging return values are never outcomes.
The reconnect policy is pure data transformation; the transport adapter owns
socket IO, waiting and runtime attachment. Deterministic tests advance timeout
and retry decisions without a live Server, sleeping or launching the desktop.
401/403, explicit rejection/revocation and incompatible welcome stop generic
retries and report a stable state while keeping runtime/results alive.
Orderly transport stop waits for connection cleanup and already received ACKs
before the owner closes execution storage. It does not interrupt that worker;
handshake and retry waits observe stop between bounded polls. Shutdown still
waits for an in-flight local request/ACK to finish. Heartbeat checks run between
ordinary request dispatches, not on an independent watchdog thread.

Pinned Jolt HTTP dependency uses an IDeref/isDone CompletableFuture, not timed
IBlockingDeref; connection setup polls isDone with a 10-second adapter deadline.
The underlying library's pre-open handshake worker cannot be aborted before it
exposes a socket; a permanently stalled handshake can outlive that deadline.
Late successful connections are immediately aborted. This is a dependency
limitation, not tool cancellation or a result-storage fallback.

## Release channel check

A Runner never looks for its own replacement. It can ask the paired Server
whether a newer build exists and offer to open that build's page:

```
GET <origin>/runner-releases/manifest.json
```

- `my-agent-runner.version/version` is the single source of the shipped version:
  both packaging projects read that literal, the desktop state shows it, and the
  transport `hello` reports it. A release bumps it before building.
- `my-agent-runner.update-check` reduces the manifest to a closed decision map
  (`:checking`, `:up-to-date`, `:available`, `:error` plus `version`,
  `download-url`, `notes-url`, `code`). Entries are validated one at a time and
  dropped when invalid, yanked, or pointing anywhere but this origin; a broken
  line for another platform never hides this one's update.
- `check!` treats a 404 (unpublished channel) and an unreachable Server as
  distinct errors and never throws. It runs on plain HTTPS, so it still works
  while the WebSocket is refused as `runner_upgrade_required`.
- The desktop runs one check at a time, cancels it on shutdown, and renders it in
  Settings and in the upgrade notice. The notice's button checks and then opens
  the download page; the Settings section shows the result and the download and
  notes links. Nothing is downloaded, executed or installed.
- Publishing is `bb my-agent-runner:manifest --version … --artifact
  PLATFORM:ARCH=PATH …`, which hashes the built artifacts and writes the channel
  directory, manifest last. The semantics live in
  [the release-channel decision](../../docs/decisions/my-agent-runner-release-channel.md).

## Focused verification

Run from this directory with Jolt >= 0.8.23, system `libsqlite3` and host OpenSSL.
Validated here using isolated Jolt 0.8.23, leaving system 0.8.14 unchanged.
No database server, SQLite CLI, JVM JDBC driver, model or external account is required.

The Bash command block below is POSIX-only. On Windows, run the dedicated
PowerShell/cmd/runtime suite instead; `runtime-test` exits immediately with an
actionable message rather than interpreting its POSIX fixtures as PowerShell:

```powershell
jolt -M:test -m my-agent-runner.windows-test
```

```bash
# Pure reconnect/heartbeat policy: no socket, sleep, database or desktop.
jolt -M:test -m my-agent-runner.reconnect-test
# Release-channel decisions: version ordering, platform/arch selection, yanks,
# foreign URLs and HTTP outcomes. No socket, artifact or desktop.
jolt -M:test -m my-agent-runner.update-check-test
# The state transitions are shared with the two Runner UIs, so they live in
# the state brick and run there:
(cd ../my-agent-runner-state && jolt -M:test -m com.zihao.my-agent-runner-state.model-test)
# Fast in-memory contracts, including concurrent duplicate acceptance.
jolt -M:test -m my-agent-runner.execution-records-test unit
jolt -M:test -m my-agent-runner.local-capabilities-test
jolt -M:test -m my-agent-runner.tool-env-test
jolt -M:test -m my-agent-runner.tool-env-integration-test
# POSIX process/runtime contracts; use windows-test on Windows.
jolt -M:test -m my-agent-runner.runtime-test unit
jolt -M:test -m my-agent-runner.network-test unit

# Native execution, separate-process persistence and fatal-write injection.
# Leading -A:test includes test entry points in native builds.
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
jolt -A:test build -m my-agent-runner.execution-records-test -o "$tmp/records-test"
bash test/run-native.sh "$tmp/records-test"
jolt -A:test build -m my-agent-runner.local-capabilities-test -o "$tmp/capabilities-test"
"$tmp/capabilities-test"
jolt -A:test build -m my-agent-runner.tool-env-integration-test -o "$tmp/tool-env-test"
"$tmp/tool-env-test"
jolt -A:test build -m my-agent-runner.runtime-test -o "$tmp/runtime-test"
bash test/run-runtime-native.sh "$tmp/runtime-test"
jolt -A:test build -m my-agent-runner.network-test -o "$tmp/network-test"
"$tmp/network-test" unit
# Explicit TLS/network contract test needs Node, ws, and openssl CLI.
# Install fixture-only dependency outside the repository's dependency manifests.
npm install --prefix "$tmp/peer" --no-package-lock --no-save ws@8.18.3
NODE_PATH="$tmp/peer/node_modules" bash test/run-transport-native.sh "$tmp/network-test"
```

The native script uses disposable databases, exits one process without closing
the handle, and opens it in other processes to verify results, missing-result
failure conversion, ACK cleanup and retained duplicate/conflict identities.
It injects real SQLite write rejection at acceptance, result persistence and
ACK, verifies exit code 1 even with a broad caller catch, and checks the durable
state afterward. These process checks protect SQLite/fatal-exit behavior that
in-memory tests alone cannot establish. They do not simulate power failure.

The capabilities tests use temporary directories and short-lived real shell
groups, including a background descendant whose parent already exited and a
TERM-resistant command. Each runtime is shut down in `finally`. They also
check explicit output offsets, ownership, parallel streams, UTF-8 truncation,
cwd/environment/stdin, directory persistence and skill discovery. `rg` and
shell dependencies above must be installed; these are native integration tests,
not namespace-loading smoke tests.

Runtime tests cover concurrent duplicate/conflicting requests, socket-independent
work, raw diff/image results, immutable status-call output ranges, restart
recovery and shutdown. Directory tests cover send failure and reconnection. The native runtime
script additionally checks cross-process singleton exclusion across IDs/data
directories, concurrent CLI changes and advertisements, SIGTERM cleanup, and
SIGKILL with a surviving tool: reacquire the lock, fail only missing results,
retain durable results and never rerun/adopt/kill the old process. The script
cleans up its own orphan group afterward; recovery itself does not do so.
It also rejects a result write with the normal exit hook installed, checks
prompt exit code 1, then verifies restart reports failure without re-execution.

The isolated native HTTPS/WSS script uses a
temporary certificate trusted only through the child process's `SSL_CERT_FILE`.
It rejects untrusted TLS, checks real HTTP device start/pending/poll and
reauthorization with the same ID, authenticated WSS, lost ACK/disconnect,
identical execute/poll without repeated side effects,
surviving process status and explicit kill, ACK cleanup, local-home context,
resources queries, directory updates, pre-welcome 401/upgrade/revocation and
post-welcome rejection. It uses a controlled Node peer; authenticated product
Server admission/session wiring remains separate. Old BAML Server integration
scripts exercise v1 and do not constitute v2 product verification. Network
fixtures are explicit and not required by the fast unit commands.

Linux x64 / Jolt 0.8.23 verifies the v2 native CLI, storage, runtime, Shell,
local capabilities, standalone kernel and HTTPS/WSS boundary. See the v2 ADR
for the focused JVM delivery tests and remaining platform/host boundaries.
Real GitHub/provider authorization and clean-machine distribution remain
unverified. SQLite uses the system native library; this is
not static linking. OpenSSL clean-machine distribution is explicitly deferred:
the native HTTP dependency still dynamically loads host OpenSSL. This change
does not repair that dependency or claim a dependency-free single executable.
