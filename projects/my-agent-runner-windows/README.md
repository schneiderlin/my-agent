# My Agent Runner — Windows x64

Native Jolt 0.8.34 application. The executable directly runs
`my-agent-runner.desktop` / the shared Runner runtime and
`components/my-agent-runner-ui`. Standalone Runner is remote-only. The Desktop
installer adds a private Missionary Native Image and release Web assets to the same host.
The shared UI's Windows scene is in the existing Runner UI Playbook.

## My Agent Desktop (Windows x64)

### Incremental offline Setup with Carte

From the repository root, with a sibling `build-a-la-carte` checkout, Babashka,
`innounp.exe`, the dependencies below, prepared offline inputs and the production
public XML key at `$HOME\.my-agent-release\public.xml`, run:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File projects\my-agent-runner-windows\build-carte.ps1
```

Pass `-Babashka C:\path\to\bb.exe` to bypass a shim. The wrapper uses the
repo-local `.runtime` toolchain and invokes `carte build --once windows`.
It caches under `.runtime/carte-windows`, writes `dist/carte/<version>` in this
project, and extracts and smoke-tests the actual installer even on a cache hit.
It does not install, sign or publish. `-Target public`, `native`, `runner` or
`payload` stops before Setup. Cargo rechecks its own dependency graph. The
Native Image rule uses the public directory only as an HTTP smoke fixture;
the installer picks up the current front end independently.

Only to seed a cold Runner cache immediately after a successful `build-package.ps1`
on the **same sources and tools**, use `-Target runner -TrustedRunnerSha256 HASH`
with that build's ZIP hash. The hash verifies the bytes, not source provenance.
Omit both arguments on subsequent builds.

### Full build

Build the host below first, including offline dependencies. Use the same pinned
Corretto JDK for `JAVA_HOME` and `PATH`, the repository's Node dependencies,
Rust 1.98.0 and the `schneiderlin/baml` **synapse-baml-0.26** fork (tested at
`e75eaacb4ebbdb4618cdd1411b4c6132b4a1e4bd`, not the older `main`). Set
`SYNAPSE_BAML_FORK_ROOT` to its absolute checkout. Use a VS 2022 x64 developer
PowerShell with Windows SDK, Python 3.11+ in a virtual environment, and
`GRAALVM_HOME` pointing at GraalVM JDK 25 x64 with Native Image (tested on
25.0.4). Keep Corretto as `JAVA_HOME`. Allow 12 GiB of heap plus native build
overhead. From the repository root:

```powershell
git submodule update --init -- components/re-frame-workspace
$env:RUSTUP_TOOLCHAIN = '1.98.0'
$project = 'projects\my-agent-runner-windows'
npm ci
npm run assets
python -m pip install -r "$project\native-image\requirements.txt"
& "$project\build-desktop-server.ps1"
& "$project\build-offline-installer.ps1" -Desktop -IsolatedTest
# Build the distribution installer without launching it:
& "$project\build-offline-installer.ps1" -Desktop
```

Rebuild host and Server together. Each Server build starts clean under
`.runtime/desktop-build`, generates BAML and Web assets, AOT-compiles the
desktop entry and traces it with the GraalVM agent. A loopback model and
simulated Runner exercise the normal Agent's memory bootstrap, BAML streaming,
tool reply, ACK and persistence. The build repeats the smoke on the x64
`-march=compatibility` image, including session handoff, restart and EOF exit.
If it fails, inspect the reported phase and regenerate the metadata by rerunning
the build. Do not copy metadata from another machine or add JVM fallback files.

Only the verified `server` directory ships: `resources/server/my-agent-server.exe`,
its DLLs, BAML license and public assets. The host starts it over private pipes;
development can still use `MY_AGENT_DESKTOP_PROJECT` and `MY_AGENT_DESKTOP_CLASSPATH`
with a JVM. Standalone Runner ZIP and slim builds omit the Server. Desktop does
not accept paired Server updates. The distribution output is
`dist/MyAgentDesktop-Setup-<version>-windows-x64.exe`. It is unsigned; review
GraalVM redistribution terms, including restrictions on paid distribution,
before release.

Desktop keeps the Runner production AppId `{A98B4B0E-F26A-4CE5-B2A8-E8AD39EABE56}`,
`Programs\My Agent Runner`, `my-agent-runner.exe`, the My Agent Runner shortcut
and `com.zihao.my-agent-runner` notification ID. Existing `%LOCALAPPDATA%\My Agent Runner`
settings keep their remote selection. Fresh profiles start in `local`, separate
from `servers`; uninstall removes programs, not either profile.

For rehearsals always use `-IsolatedTest` (AppId `{F410AC34-FE5D-475E-84DC-26C6881BFB23}`),
an empty temporary `/DIR` and an isolated `-UninstallDataDir`. This skips real
notification registration and places the shortcut beside the test uninstaller.
Setup isolation alone does **not** isolate the running application. Launch only
from a child process with a disposable `USERPROFILE` (including `AppData\Roaming`),
`LOCALAPPDATA`, `APPDATA`, `TEMP` and `TMP`. Set `MY_AGENT_RUNNER_TEST=1` and
`MY_AGENT_RUNNER_TEST_APP_DATA` to the same absolute directory as `--data-dir`
to isolate native logs and WebView2 as well. Do not pass `--preview` when
testing Server lifecycle. Never launch the rehearsal shortcut directly.

## Signed Desktop updates (Windows PowerShell 5.1)

Use the same rebuilt host and verified Server for Setup and the full Desktop
ZIP. A Setup built without either trust parameter omits `desktop-channel.json`
and disables Desktop updates. Supplying just one fails the build. The standalone
Runner's `-UpdateZip`, paired Server and `updates` cache cannot authorize a
Desktop update. No signing key is needed to build Setup.

### Publishing to my-agent.chat

On the prepared interactive Windows build host, from the repository root, run
`powershell -NoProfile -File projects\my-agent-runner-windows\release.ps1 X.Y.Z`
**only for an approved production release**. This edits the Runner version in
the current checkout, builds the host and Native Image, tests updates and the
previous Desktop ZIP → new Setup upgrade, signs the channel and publishes to
`https://my-agent.chat/runner-releases/desktop/`. It checks each public download
before promoting the manifest and checks the result with the packaged updater.
The parent Runner manifest is separate. A channel-enabled Setup includes the
offline WebView2 installer but downloads Code Intelligence on demand.

Keep `%USERPROFILE%\.my-agent-release` private and backed up securely. It holds
`private.xml`, `public.xml`, the published `manifest.json` and versioned outputs.
Never serve this directory. Retain the previous ZIP and any referenced worker.
Start from a verified signed history. If a publish stops, compare local and
public manifest hashes and staged files before retrying. Never reuse a live
version for different bytes. The builder needs the pinned dependencies above,
GraalVM 25 (`GRAALVM_HOME` or `.runtime\graalvm`), OpenSSH, curl, tar and innounp.

`release.ps1 renew` signs the same releases for another 14 days. The Windows
task `MyAgentDesktop-RenewManifest` runs this command on Mondays at 11:00 local
time as the logged-in user. Keep this checkout at the registered path and the
host online. Inspect Task Scheduler and `%USERPROFILE%\.my-agent-release\renew.log`
after failures. Moving the checkout requires updating the task action.

### Manual signing

```powershell
$project = 'projects\my-agent-runner-windows'
$channel = @{DesktopSource='https://updates.example.org/desktop/manifest.json';
             DesktopPublicKey='D:\release\desktop-public.xml'}
& "$project\build-offline-installer.ps1" -Desktop -Slim @channel
$sign = @{SigningKey='D:\protected\desktop-private.xml'; OutputDirectory='D:\release\stable'}
& "$project\build-desktop-update.ps1" @channel @sign
# To retract an existing version or extend the signed expiry without a new ZIP:
& "$project\build-desktop-update.ps1" @channel @sign -Withdraw 0.2.6
& "$project\build-desktop-update.ps1" @channel @sign -Renew
```

Provision a dedicated RSA key (3072 bits or larger, .NET RSA XML) outside the
checkout, package inputs and served directory. Protect the private file with
signer-only permissions. Keep the local signed history in `OutputDirectory`;
never reuse versions or run two signers concurrently. Signing is local only.
Serve all referenced ZIPs before atomically replacing `manifest.json`. Keep
earlier `intelligence-<version>-windows-x64.zip` files while newer releases
reference them. The `desktop-<version>-from-<previous>-windows-x64.zip` is
optional; keep the full ZIP for older clients and changed local installations.
All use RSA PKCS#1 v1.5/SHA-256; the ZIP signature is
inside the signed manifest. The envelope contains base64 UTF-8 JSON and its
signature. This does not sign the Setup executable with Authenticode. Renew
before 14 days. Serve uncached manifests without redirects; expiry bounds but
cannot prevent replay of an earlier still-valid manifest by a compromised host.
ZIPs must fit within 1 GiB. Only `-IsolatedTest` permits `http://127.0.0.1`.

`-Desktop -Slim` embeds a Microsoft-signed bootstrapper. Setup needs Internet
only if WebView2 is missing. Omit `-Slim` and both channel parameters for a
self-contained offline installer with WebView2 and Code Intelligence. With a
channel, the first authorized definition lookup asks to install the signed
worker. Right-click the tray icon and choose **组件与插件** to install, check
for an update or remove it. The worker remains independent of the core ZIP.

For third-party distribution, share a Windows x64 protocol-1 ZIP directly
(see [Countdown](../../bases/my-agent-plugin/countdown/README.md)). Put
`plugin.json`, one `.exe` and optional `skills/<name>/SKILL.md` files at the
archive root, without directory entries. Use a numeric `major.minor.patch`
version. Choose **从 ZIP 安装第三方插件** in the same tray menu. Only trust
publishers whose executable may run as your Windows user. Disable to block
new launches; re-enable to grant access again. Uninstall before replacing a
local package. Restart Desktop to refresh cached tool lists. These actions
apply only to packages installed from the local picker in this profile.

Windows Desktop keeps the host alive until the helper has locked the update,
checked the installed channel and pinned the host process handle. Per-attempt
Ready and Commit events prevent a late helper from installing after the host's
30-second preparation timeout. A failed handoff resumes the current session.
After Commit the helper waits up to 180 seconds on that handle, never kills
the host and never starts another copy on an exit timeout.

The helper rechecks the installed channel after exit and the signed offer
immediately before promotion. A private trial profile copies stopped `local/server` data, never
remote settings. The candidate probes the database, Web assets and local Runner
without a WebView. Keep enough space for the download, expanded candidate and
trial data. Until `pending.json` becomes `accepted-<id>.json`, normal startup is
blocked. A failed probe or switch restores the old program. After commit the
new program owns writes; never copy the trial database back. Keep migrations
compatible with this policy; a destructive migration requires a separate backup
and recovery plan before release.

On relaunch, Desktop signals startup only after the WebView is ready and the
selected workspace has started (including the local Runner connection in local
mode). An early exit or a 120-second startup timeout is recorded in
`<data-dir>\desktop-updates\<version>\install.log`, without reverting an
accepted version. Updates run the **installed** helper: builds through 0.2.15
still use the old PID check for their first upgrade. Use Setup if that fails.

After interruption, quit both processes and run the **copied helper for the
pending target version**. Recovery works offline even between directory moves:

```powershell
$install = "$env:LOCALAPPDATA\Programs\My Agent Runner"
$target = (Get-Content -Raw "$install.desktop-update\pending.json" | ConvertFrom-Json).to
$helper = "$env:LOCALAPPDATA\My Agent Runner\desktop-updates\$target\desktop-update.ps1"
powershell -NoProfile -ExecutionPolicy Bypass -File $helper -Recover -InstallDirectory $install
```

Reopen Desktop after recovery. The previous program directory is retained until
the next successful update or uninstall. Run `clojure -M:windows-test updates --full`
for the disposable loopback signing and recovery test (no real installation).

## Build (PowerShell, repository root)

Requires Windows 11 x64, Jolt **0.8.34**, Visual Studio 2022 C++ x64 tools +
Windows SDK, CMake >= 3.20, Git, Python 3.11+, Clojure CLI and Node/npm. The bundled
[code intelligence worker](../code-intelligence/README.md) requires Corretto
**21.0.12.1** and `clj-kondo.exe` **2026.08.04** on PATH. The scoped UI
alias and npm lockfile avoid unrelated workspace services/submodules. The build fetches webview 0.12.0 at exactly
`3ab4b5d722438fc8a13e6ca830c5e2372d19a01d` (same as macOS).

`native/desktop-webview.cmake` is a verbatim Synapse build module. Normal
builds need no Synapse checkout or credentials. To refresh it, change the
revision below and run this from the My Agent root in Git Bash with a local
Synapse checkout. Review the single-file diff before distribution.

```sh
revision=d4079c17d066a0fa7b97d534541b3ed026c52862
module=projects/my-agent-runner-windows/native/desktop-webview.cmake
git -C ../synapse show "$revision:scripts/desktop-webview/windows.cmake" > "$module.tmp" && mv "$module.tmp" "$module"
```

Carte tracks the entire `native` directory. A module change invalidates the
Runner build. Rebuild the Runner ZIP before staging Desktop: the ZIP now owns
both `licenses/webview-LICENSE` and `licenses/webview2/LICENSE.txt`, so staging
from cache needs no CMake build tree. The offline Evergreen installer still
comes from `prepare-offline-dependencies.ps1`.

Provide a trusted, redistributable OpenSSL **3.5+** x64 directory containing
`libcrypto-3-x64.dll`, `libssl-3-x64.dll` and its LICENSE/NOTICE files.
Jolt's HTTP transport loads Windows roots through `org.openssl.winstore:`.
OpenSSL 3.0 does not support that store: a browser may work while native login
fails with `unable to get local issuer certificate`. Do not disable TLS verification
or trust a certificate downloaded from the failing endpoint. The build rejects
older OpenSSL DLL versions before replacing its output package.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File projects\my-agent-runner-windows\build-package.ps1 -Jolt C:\tools\jolt\jolt.exe -OpenSslDirectory C:\tools\openssl
```

`-SkipUi` reuses an already released shared desktop UI. Normal builds compile it.
Output: `dist\My Agent Runner\` and `dist\my-agent-runner-windows-x64.zip`.
The ZIP includes the GUI-subsystem exe, webview.dll, desktop_shell.dll, UI
assets, OpenSSL DLLs, app-local Microsoft VC143 runtime DLLs, and license notices.
Windows supplies winsqlite3.dll/UCRT. Both `webview.dll` and `desktop_shell.dll`
link Microsoft's `WebView2LoaderStatic.lib` from the same NuGet SDK. No separate
WebView2Loader.dll or Jolt installation is needed at runtime. The machine **must
have Microsoft Edge WebView2 Evergreen Runtime** installed. Offline packages
bundle `rg.exe`; search calls and spawned shells resolve it app-locally without
changing the user's PATH. Shell selection remains pwsh → powershell → cmd.

## Build the offline installer

The installer pins and checksum-verifies ripgrep, WebView2 Evergreen, and
OpenSSL packaging inputs. Downloads happen only while preparing the package;
the generated setup executable performs no network requests.

```powershell
$project = 'projects\my-agent-runner-windows'
& "$project\prepare-offline-dependencies.ps1"
& "$project\build-package.ps1" `
  -Jolt C:\tools\jolt\jolt.exe `
  -OpenSslDirectory projects\my-agent-runner-windows\.runtime\offline\openssl
& "$project\build-offline-installer.ps1" -SkipDependencies
```

Output: `dist\MyAgentRunner-Setup-<version>-windows-x64.exe`. The per-user
installer bundles the complete Runner, ripgrep, and Microsoft's full WebView2
Evergreen Standalone Installer (no setup-time downloads). Runtime installation
is skipped when already present. Customers run only Setup.exe, with no source
checkout, development tools, scripts, or administrator rights required.

For a much smaller setup executable, build the slim variant:

```powershell
& .\projects\my-agent-runner-windows\build-offline-installer.ps1 -Slim
```

Output: `dist\MyAgentRunner-Setup-<version>-windows-x64-slim.exe`. It contains
the complete Runner and app-local tools but omits the 200+ MiB WebView2 offline
runtime. It performs no downloads and refuses installation without modifying the
existing Runner when WebView2 is missing. Install Microsoft's Evergreen WebView2
Runtime separately, then rerun it. Full and slim installers share the production
AppId and can upgrade one another.

Both installers record a setup log automatically. After Setup closes, look next
to the downloaded `.exe` for `MyAgentRunner-Setup-*.log`, even if installation
failed. If that folder is not writable or Setup exits before it can save the
copy, look for the original `Setup Log *.txt` in `%TEMP%`. An explicit
`/LOG=<path>` still writes to the specified path instead.

The default install path remains `%LOCALAPPDATA%\Programs\My Agent Runner`, so
it upgrades the existing manual installation. Quit Runner before running a new
Setup.exe. Setup refuses to replace a running target, atomically promotes
complete program files, retains one previous program copy for recovery, and
never modifies data under `%LOCALAPPDATA%\My Agent Runner` or WebView2 profiles.
Uninstall likewise removes programs but preserves data. The selected destination
must be empty or an existing My Agent Runner installation. Keep Setup.exe outside
the destination directory; Setup reports this mistake instead of mixing the
installer with program files. The Start Menu shortcut is selected by default
on every install so Windows can find the Runner by name. The shortcut carries
the same AppUserModelID as the per-user notification registration, which Windows
requires before it accepts Toasts from an unpackaged desktop app. The shortcut
can be disabled for that install; Setup removes an existing shortcut when the
option is disabled, and defaults it on again during the next upgrade.

## Windows release checks

From the repository root, use the Clojure CLI with the build JDK. No JVM is
added to the distributed Desktop. Run one installer test at a time on an
interactive Windows desktop. Build the current host and Native server first;
these checks use the existing outputs, not the source tree. Prepare the pinned
offline dependencies before `build`, `install` or `rc`.

| `clojure -M:windows-test` argument | Scope |
| --- | --- |
| `quick` (default) | Exercise real file replacement failures in a disposable directory, then run or reuse `updates`. No Setup. |
| `updates` | Real PowerShell updater with a temporary signing key, loopback channel and simulated host. Tests withdrawal, interrupted recovery, delta fallback and worker integrity. |
| `smoke` | Stage Desktop, open the actual window, check the packaged server, WebView2, fresh transport connection and database, then quit via the tray. No Setup. |
| `build` | Compile isolated Setup only. Do not distribute it or launch it manually: the uninstall path belongs to that run. |
| `install` | Compile once, install, reinstall the same version, verify shortcuts, live-target refusal, failed replacement, native startup, preview and uninstall. |
| `rc --previous DIR` | Run quick and smoke, then the isolated installer lifecycle with a trusted, unpacked previous Desktop **program directory**, not a user profile. Seed it before first launch and verify database preservation during Setup and uninstall. |

Only `updates` reuses a pass for up to 30 days. `.runtime/test-results/updates.edn`
records the timestamp, script and test hashes, Windows, PowerShell, CLR and JDK.
Use `--full` to bypass it. `--slim` selects the slim installer. `--runner` on
`build` or `install` selects remote-only Runner instead of Desktop. Place options
before `--previous`. An identical host is rejected as an upgrade baseline.

`install` and `rc` run real Inno Setup with a separate AppId, temporary program,
shortcut and profile directories. They require WebView2 already installed and
temporarily register an isolated uninstaller in HKCU. The preview probe uses the
clipboard. They do not test production file associations, notification registration,
old Setup registry history, missing WebView2, or semantic migration of customer
threads. Verify those separately on a disposable machine before distribution.

## In-app updates

The default per-user installation supports **Check for updates**, **Download**,
then **Install and restart**. Runner verifies the ZIP again before quitting. A
detached helper waits for the process to exit, replaces only the program files,
then relaunches Runner. It preserves user data, WebView2 profiles, and existing
shortcuts. Portable copies and custom Setup destinations still update manually.
If the replacement or relaunch fails, see `<data-dir>\updates\<version>\install.log`.

Prepare offline dependencies, then add `-UpdateZip` to `build-windows` to
produce `dist\runner-<version>-windows-x64.zip` with app-local ripgrep. Use that
ZIP for the `windows:x64` manifest entry; Setup.exe is for manual installation.
Existing builds without an updater must be upgraded once with Setup.exe.

## Install for the current Windows user

After building (or if `dist\My Agent Runner` already exists), from the repository root:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File projects\my-agent-runner-windows\install.ps1
```

No administrator privileges are needed. The script copies the **entire** package
to `%LOCALAPPDATA%\Programs\My Agent Runner` and creates
`%APPDATA%\Microsoft\Windows\Start Menu\Programs\My Agent Runner.lnk`.
Press the Windows key and search **My Agent Runner** to launch it (Windows search
may take a moment to refresh). The shortcut targets the installed exe, uses the
installation directory as its working directory and the exe as its icon.
`-PackageDirectory <path>` can select another built package.

To update, use the app's **Quit** command first, then run the same task. The script
refuses to replace a running Runner, stages the complete package beside the
installation, and rolls program files back if replacement/shortcut creation fails.
It refuses package/install reparse points and never deletes or modifies
`%LOCALAPPDATA%\My Agent Runner` user data. It does not launch the app, download
dependencies, or rebuild a missing package; use the build command above first.

The install also registers this machine's notification identity for the current
user: `HKCU\Software\Classes\AppUserModelId\com.zihao.my-agent-runner` with
`DisplayName`, `IconUri` and `ShowInSettings`. Windows refuses to deliver a Toast
for an unregistered id, so a Runner started straight from an unzipped folder
reports system notifications as unavailable until it is installed. Uninstall
removes the identity along with the program files; delivered notifications and
the per-user notification settings belong to Windows and are left alone.
At startup the native host assigns that same AppUserModelID to its process before
creating any UI, so the process, shortcut and Toast notifier have one identity.
Windows creates the per-app sender setting only after the first Toast. Until then
the missing setting means that the user has not denied notifications, so the
Runner permits first delivery instead of reporting the installed host unavailable.

## Run

Extract the whole package to a writable location, then open `my-agent-runner.exe`.
Assets/DLLs resolve relative to the executable, not the launch working directory.
The host sets `WEBVIEW2_USER_DATA_FOLDER` to `%LOCALAPPDATA%\My Agent Runner\WebView2`.
Older builds using webview's internal loader used `%APPDATA%\my-agent-runner.exe\EBWebView`.
Preserve both locations on update; do not clear or move a profile to repair login.

```powershell
& '.\projects\my-agent-runner-windows\dist\My Agent Runner\my-agent-runner.exe' --preview
& '.\projects\my-agent-runner-windows\dist\My Agent Runner\my-agent-runner.exe' --server https://agent.example.com
```

Windows user-home paths use `%USERPROFILE%`, not `HOME` or the launch working
folder. Explorer and Start Menu launches do not need a `HOME` environment variable.

Data: `%LOCALAPPDATA%\My Agent Runner` (override with `--data-dir`). Shared
starting folders/settings and per-server credentials/execution profiles have the
same semantics as macOS. Logs always use `%LOCALAPPDATA%\My Agent Runner\Logs`;
on startup a runner.log larger than 5 MiB replaces runner.log.1 (same startup
rotation policy as macOS). Quit shuts down the runtime and owned processes;
closing the window only hides it. Tray Open restores/clamps the window to the
nearest monitor work area. The host is per-monitor-DPI-aware and re-adds its
tray icon after Explorer restart. Folder removal never deletes files.

A second launch asks the existing tray host to show its window and then exits.
Other startup failures remain in the desktop shell with a stable `RUN-*` support
code, retry, copy-diagnosis, open-diagnostics and exit actions. The copied report
contains platform/version/stage metadata and a short reference, but no tokens,
account data, configured folders, exception messages or file contents. The same
reference is written to `runner.log` with bounded safe stack-frame metadata.

Preview loads the real bridge/UI without runtime startup or the singleton lock,
including when sign-in/server settings are used. It is not evidence of a live
device authorization or WSS session. A normal launch uses the same shared
device authorization/runtime implementation as macOS.

Sign-in uses one single-flight worker for device authorization and session
handoff. While starting, the Server page disables sign-in. While waiting it shows
**Open browser again**, which reopens the same native-private verification URL
without starting a second grant or worker. Completion, denial or expiry clears
the URL and releases the slot. Browser-opening failure keeps the grant available
for another open attempt; transient polling/network failures retry that grant
until its deadline rather than starting another one. Browser opening returns
success/failure from both native hosts. All login progress/errors appear inline
on the Server page, never in a native modal dialog. Logs record
only fixed login stage/error categories and numeric ShellExecute failures, never
authorization URLs, tokens, credential paths or exception bodies.

## Focused native verification

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File projects\my-agent-runner-windows\test-preview.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File projects\my-agent-runner-windows\test-html-snapshot.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File projects\my-agent-runner-windows\test-desktop-shell.ps1
clojure -M:windows-test install --runner
# Verify the installed app by launching through its real Start menu shortcut:
powershell -NoProfile -ExecutionPolicy Bypass -File projects\my-agent-runner-windows\test-preview.ps1 -Binary "$env:LOCALAPPDATA\Programs\My Agent Runner\my-agent-runner.exe" -Shortcut "$env:APPDATA\Microsoft\Windows\Start Menu\Programs\My Agent Runner.lnk"
clj-kondo --lint components/my-agent-runner projects/my-agent-runner-windows
git diff --check
```

The harness launches the **packaged exe** with `--preview` and
`MY_AGENT_RUNNER_TEST=1`. Only that combination enables the registered
`MyAgentRunner.Test` message hook and JS bridge probe. It checks Unicode
clipboard round-trip, rendered UI, close-to-hide, Open, remove/re-add through
the real TaskbarCreated handler, offscreen-window recovery, per-monitor DPI
awareness, preview sign-in/settings without runtime/lock, and Quit/exit code. It does not terminate
Explorer or use production timers. Run on an interactive desktop with no other
Runner test instance. Physical tray clicking, real Explorer restart, mixed-DPI
monitor unplug, sleep/resume and live server authorization still need release QA.
The separate HTML snapshot check calls the packaged Windows desktop-shell export
against a real hidden WebView2 controller, verifies stable input rejection, and
decodes the rendered PNG at the requested scaled dimensions without using the
user's Runner profile. The desktop-shell suite compiles the shell sources with
`native\desktop_shell_test.cpp` into `.runtime\shell-build\Release\desktop_shell_test.exe`
and drives the same C entry points Jolt calls: notification permission projection,
delivery and Thread identity while hidden, activation raising the existing window,
foreground suppression, dispose and re-initialization. It pins host state through
`MY_AGENT_RUNNER_TEST_NOTIFICATION_PERMISSION`, so it never shows a real
notification and never reads the user's notification settings.

## Distribution status

The repository produces a portable ZIP and a per-user offline
installer/uninstaller. They are **not Authenticode-signed**; SmartScreen
reputation, redistribution license audit and clean-machine
release verification remain release work. Uninstall removes program and recovery
files but deliberately preserves credentials, ledgers, logs, settings, and
WebView2 profiles.

Jolt's default executable carries an EOF boot overlay. The build preserves
that payload across Windows icon-resource updates. **Do not Authenticode-sign
this artifact as-is**: signing appends data after that trailer. A future signed
release must use/test Jolt's `--signable` image build before applying signatures.
