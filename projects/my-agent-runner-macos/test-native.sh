#!/usr/bin/env bash
set -euo pipefail

project_root="$(cd "$(dirname "$0")" && pwd)"
runtime="$project_root/.runtime/native-test"
binary="$runtime/desktop-shell-test"

mkdir -p "$runtime"
clang -fobjc-arc -O0 -g -Wall -Wextra -Werror -mmacosx-version-min=13.0 \
  -framework Cocoa \
  -framework UserNotifications \
  -framework WebKit \
  -framework AVFoundation \
  -framework CoreMedia \
  -framework MediaPlayer \
  "$project_root/native/desktop_shell.m" \
  "$project_root/native/html_snapshot.m" \
  "$project_root/native/music_player.m" \
  "$project_root/native/desktop_shell_test.m" \
  "$project_root/native/html_snapshot_test.m" \
  "$project_root/native/music_player_test.m" \
  -o "$binary"
"$binary"
