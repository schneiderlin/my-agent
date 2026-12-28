#!/usr/bin/env bash
set -euo pipefail
[[ $(uname -s) == Darwin ]] || { echo 'Desktop devctl requires macOS.' >&2; exit 1; }
cd "$(dirname "$0")"
project=$PWD
root=$(cd ../.. && pwd)
runtime="$root/.runtime/my-agent-desktop"
server="$root/projects/my-agent-missionary"
if lsof -t "$HOME/.my-agent-runner/runner.lock" >/dev/null 2>&1; then
  echo 'Quit the running My Agent Runner from its menu bar, then start Desktop again.' >&2
  exit 1
fi

(
  cd "$root"
  [[ -s bases/my-agent-web/resources/public/js/my-agent-web-rf2/main.js ]] || {
    echo 'Start the Web build with npm run watch and wait for it to finish.' >&2; exit 1;
  }
  [[ -f .runtime/baml-relay/classes/native/macos-aarch64/libbridge_java.dylib ]] || {
    echo 'Run bash projects/my-agent-missionary/build-baml.sh first.' >&2; exit 1;
  }
)

# Use the standalone build for native dependencies only. Its packaged core and
# launcher would load an old Runner and redirect the devctl log to ~/Library.
base="$project/dist/My Agent Runner.app/Contents"
if [[ ! -x "$base/MacOS/my-agent-kernel" || ! -d "$base/Resources/intelligence" ||
      ! -f .runtime/native/libwebview.dylib || ! -f .runtime/native/libdesktop_shell.dylib ||
      -n $(find native \( -name '*.m' -o -name '*.h' \) -newer .runtime/native/libdesktop_shell.dylib -print -quit) ]]; then
  bash ./build-app.sh
fi
ui="$root/.runtime/my-agent-runner-macos/ui/main.js"
if [[ ! -s "$ui" || -n $(find "$root/components/my-agent-runner-ui/src" "$root/components/my-agent-runner-state/src" -newer "$ui" -print -quit) ]]; then
  # Inline settings need one bundle, separate from the watched Web application.
  (cd "$root" && clojure -M:dev -m shadow.cljs.devtools.cli --force-spawn release my-agent-runner-desktop)
fi

contents="$runtime/My Agent Dev.app/Contents"
mkdir -p "$contents/MacOS" "$contents/Resources" "$runtime/data"
chmod 700 "$runtime/data"
if ! cmp -s "$(command -v jolt)" "$contents/MacOS/jolt"; then
  cp -pL "$(command -v jolt)" "$contents/MacOS/jolt.new"
  mv -f "$contents/MacOS/jolt.new" "$contents/MacOS/jolt"
fi
sed -e 's/com.zihao.my-agent-runner/com.zihao.my-agent-dev/g' -e 's/My Agent Runner/My Agent Dev/g' \
    -e 's/<string>my-agent-runner<\/string>/<string>jolt<\/string>/' "$base/Info.plist" > "$contents/Info.plist"
ln -sfn "$base/MacOS/my-agent-kernel" "$contents/MacOS/my-agent-kernel"
ln -sfn "$base/Resources/intelligence" "$contents/Resources/intelligence"
ln -sfn "$base/Resources/AppIcon.icns" "$contents/Resources/AppIcon.icns"
ln -sfn "$ui" "$contents/Resources/runner-ui.js"
ln -sfn "$root/components/my-agent-runner-ui/resources/public/my-agent-runner-ui/styles.css" "$contents/Resources/runner-ui.css"
export MY_AGENT_RUNNER_ASSETS="$contents/Resources"
export MY_AGENT_DESKTOP_PROJECT="$server" MY_AGENT_DESKTOP_DEVCTL=1
unset MY_AGENT_DESKTOP_PROGRAM MY_AGENT_DEV_COMPONENTS
if [[ -e "$runtime/data/local/server/datalevin-only.edn" ]]; then
  export MY_AGENT_DESKTOP_PROGRAM="$runtime/server-program"
  # Only the local Server consumes this channel. Do not enable app updates for Jolt.
  if [[ -n ${DESKTOP_SOURCE:-}${DESKTOP_PUBLIC_KEY:-} ]]; then
    version=$(sed -n 's/^(def version "\([0-9][0-9.]*\)")$/\1/p' "$root/components/my-agent-runner/src/my_agent_runner/version.clj")
    python3 "$project/desktop-release.py" configure-dev "$runtime" "${DESKTOP_SOURCE:?}" "${DESKTOP_PUBLIC_KEY:?}" "${version:?}"
  elif [[ -f "$runtime/component-source/manifest.json" && -f "$runtime/desktop-channel.json" ]] &&
       [[ $(plutil -extract source raw "$runtime/desktop-channel.json") == https://my-agent-dev.invalid/components/manifest.json ]]; then
    export MY_AGENT_DEV_COMPONENTS="$project/dev-components.py"
  fi
  MY_AGENT_DESKTOP_CLASSPATH=$(sed "s|^|$MY_AGENT_DESKTOP_PROGRAM/|" "$MY_AGENT_DESKTOP_PROGRAM/classpath" | paste -sd : -)
else
  MY_AGENT_DESKTOP_CLASSPATH=$(cd "$server" && clojure -Spath -M:baml)
fi
export MY_AGENT_DESKTOP_CLASSPATH
export DYLD_LIBRARY_PATH="$project/.runtime/native:$base/Frameworks"
if [[ -f "$runtime/data/local/tailnet.edn" ]]; then
  export MY_AGENT_TAILNET_WEB="$runtime/tailnet-web"
  # exec preserves this PID. The publisher exits with this Desktop, not the shared watch.
  python3 "$project/tailnet-web.py" "$$" </dev/null &
fi
exec "$contents/MacOS/jolt" -m my-agent-runner.desktop --data-dir "$runtime/data"
