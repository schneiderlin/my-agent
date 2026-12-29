#!/usr/bin/env bash
set -euo pipefail
project=$(cd "$(dirname "$0")" && pwd)
app=$1 version=$2 identifier=$3
resources="$app/Contents/Resources"
bin="$app/Contents/MacOS"
if [[ ${4:-} == --carte ]]; then
  # Carte has already assembled a private bundle. Never use release credentials.
  unset DEVELOPER_ID_APPLICATION DESKTOP_SOURCE DESKTOP_PUBLIC_KEY
  adhoc="$(dirname "$app")/adhoc.plist"
else
  server="$project/.runtime/desktop-server"
  ditto "$server/server" "$resources/server"
  cp "$server/libbridge_java.dylib" "$app/Contents/Frameworks/"
  swiftc -target arm64-apple-macos13 -O "$project/native/desktop_update.swift" -o "$bin/desktop-update"
  adhoc="$project/.runtime/adhoc.plist"
fi
test -s "$resources/server/public/js/my-agent-web-rf2/main.js"
test -s "$resources/server/server.args"
identity=${DEVELOPER_ID_APPLICATION:--}
sign=(codesign --force --sign "$identity" --options runtime)
core="$project/native/core.plist"
if [[ $identity != - ]]; then
  [[ $identity == 'Developer ID Application: '* && ${DESKTOP_ISOLATED:-0} == 0 ]]
  sign+=(--timestamp)
else
  # Ad hoc code has no Team ID. Only this local build needs the exception.
  cp "$core" "$adhoc"
  core="$adhoc"
  /usr/libexec/PlistBuddy -c 'Add :com.apple.security.cs.disable-library-validation bool true' "$core"
fi
if [[ -n ${DESKTOP_SOURCE:-}${DESKTOP_PUBLIC_KEY:-} ]]; then
  [[ $identity != - || ${DESKTOP_ISOLATED:-0} == 1 ]] || { echo 'Ad hoc channels must be isolated' >&2; exit 2; }
  python3 "$project/desktop-release.py" configure "$app" "${DESKTOP_SOURCE:?}" "${DESKTOP_PUBLIC_KEY:?}"
fi
runtime="$resources/intelligence/runtime"
while IFS= read -r -d '' file; do
  "${sign[@]}" "$file"
done < <(find "$runtime" -type f \( -name '*.dylib' -o -name jspawnhelper -o -path '*/bin/*' \) ! -path '*/bin/java' -print0)
"${sign[@]}" --entitlements "$project/native/java.plist" "$runtime/bin/java"
for file in "$resources/intelligence/clj-kondo" "$app/Contents/Frameworks/"*.dylib "$bin/desktop-update"; do
  "${sign[@]}" "$file"
done
"${sign[@]}" --entitlements "$core" "$bin/my-agent-kernel"
"${sign[@]}" --identifier "$identifier" --entitlements "$core" "$bin/my-agent-runner-core"
"${sign[@]}" "$app"
codesign --verify --deep --strict "$app"
if [[ ${4:-} != --carte && $identity == - && ! -e "$resources/desktop-channel.json" ]]; then
  ditto -c -k --keepParent "$app" "$(dirname "$app")/desktop-$version-macos-arm64-adhoc.zip"
fi
echo "$app ($version)"
