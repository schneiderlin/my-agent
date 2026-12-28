#!/usr/bin/env bash
set -euo pipefail

project_root="$(cd "$(dirname "$0")" && pwd)"
source_app="$project_root/dist/My Agent Runner.app"
install_root="${MY_AGENT_RUNNER_INSTALL_DIR:-$HOME/Applications}"
installed_app="$install_root/My Agent Runner.app"
open_after_install=true
pin_to_dock=true
staging_root=""
backup_app=""
replacement_installed=false
committed=false

cleanup() {
  status=$?
  if [[ "$committed" != true ]]; then
    if [[ "$replacement_installed" == true ]]; then
      rm -rf "$installed_app"
    fi
    if [[ -n "$backup_app" && -e "$backup_app" ]]; then
      mv "$backup_app" "$installed_app"
    fi
  fi
  if [[ -n "$staging_root" && -d "$staging_root" ]]; then
    rm -rf "$staging_root"
  fi
  exit "$status"
}
trap cleanup EXIT

installed_runner_is_running() {
  while read -r pid executable; do
    if [[ "$executable" == "$installed_app/Contents/MacOS/my-agent-runner" ||
          "$executable" == "$installed_app/Contents/MacOS/my-agent-runner-core" ]]; then
      return 0
    fi
  done < <(ps -axo pid=,comm=)
  return 1
}

for arg in "$@"; do
  case "$arg" in
    --no-open) open_after_install=false ;;
    --no-dock) pin_to_dock=false ;;
    *)
      echo "Usage: $0 [--no-open] [--no-dock]" >&2
      exit 2
      ;;
  esac
done

mkdir -p "$install_root"
if [[ -L "$installed_app" ]]; then
  echo "Refusing to replace symlinked application: $installed_app" >&2
  exit 1
fi
if installed_runner_is_running; then
  echo "Quit My Agent Runner before installing an update." >&2
  exit 1
fi

"$project_root/build-app.sh"
staging_root="$(mktemp -d "$install_root/.my-agent-runner-install.XXXXXX")"
staged_app="$staging_root/My Agent Runner.app"
ditto "$source_app" "$staged_app"
if [[ -e "$installed_app" ]]; then
  backup_app="$staging_root/previous.app"
  mv "$installed_app" "$backup_app"
fi
mv "$staged_app" "$installed_app"
replacement_installed=true
"/System/Library/Frameworks/CoreServices.framework/Frameworks/LaunchServices.framework/Support/lsregister" \
  -f "$installed_app"

if $pin_to_dock; then
  dock_result="$(swift "$project_root/native/pin_dock.swift" "$installed_app")"
  if [[ "$dock_result" != "unchanged" ]]; then
    killall Dock
  fi
fi

committed=true
rm -rf "$staging_root"
staging_root=""

if $open_after_install; then
  open "$installed_app"
fi

echo "$installed_app"
