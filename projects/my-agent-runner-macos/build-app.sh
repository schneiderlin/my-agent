#!/usr/bin/env bash
set -euo pipefail

project_root="$(cd "$(dirname "$0")" && pwd)"
repo_root="$(cd "$project_root/../.." && pwd)"
runtime="$project_root/.runtime"
webview_source="${WEBVIEW_SOURCE:-$runtime/webview}"
webview_commit="3ab4b5d722438fc8a13e6ca830c5e2372d19a01d"
# The shipped version has one source: the Clojure namespace the runtime reads.
version_source="$repo_root/components/my-agent-runner/src/my_agent_runner/version.clj"
source_version="$(sed -n 's/^(def version "\([0-9][0-9.]*\)")$/\1/p' "$version_source")"
app_version="${APP_VERSION:-${source_version:?Cannot read the Runner version from $version_source}}"
bundle_identifier="com.zihao.my-agent-runner"
app="$project_root/dist/My Agent Runner.app"
server_modules=""
if [[ $# == 2 && $1 == --carte-host ]]; then
  # Only the native shell and bundle metadata. Never reuse the live checkout.
  runtime="$2/host-build"
  mkdir "$runtime"
  if [[ -d "$webview_source/.git" ]]; then
    git clone --quiet --no-checkout --shared "$webview_source" "$runtime/webview"
  fi
  webview_source="$runtime/webview"
  app="$runtime/host"
  app_version="${source_version:?Missing Runner version}"
elif [[ $# == 1 && $1 == --desktop ]]; then
  server_modules="jdk.crypto.ec,jdk.management,java.instrument,java.sql.rowset,java.management.rmi,jdk.charsets"
  [[ $app_version == "$source_version" ]] || { echo 'Use the compiled version for Desktop' >&2; exit 2; }
  bash "$project_root/build-desktop-server.sh"
  app="$project_root/dist/desktop/My Agent Runner.app"
  mkdir -p "$project_root/dist/desktop"
elif [[ $# != 0 ]]; then
  echo 'Usage: build-app.sh [--desktop]' >&2; exit 2
fi
openssl_prefix="${OPENSSL_PREFIX:-$(brew --prefix openssl@3)}"

native="$runtime/native"
iconset="$runtime/AppIcon.iconset"
mkdir -p "$runtime" "$native"

if [[ ! -d "$webview_source/.git" ]]; then
  git clone --filter=blob:none https://github.com/webview/webview.git "$webview_source"
fi
git -C "$webview_source" cat-file -e "$webview_commit^{commit}" 2>/dev/null || git -C "$webview_source" fetch --quiet origin "$webview_commit"
git -C "$webview_source" checkout --quiet --detach "$webview_commit"

cmake -S "$webview_source" -B "$runtime/webview-build" \
  -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_OSX_DEPLOYMENT_TARGET=13.0 \
  -DWEBVIEW_BUILD_SHARED_LIBRARY=ON \
  -DWEBVIEW_BUILD_DOCS=OFF \
  -DWEBVIEW_BUILD_EXAMPLES=OFF \
  -DWEBVIEW_BUILD_TESTS=OFF \
  -DWEBVIEW_ENABLE_CHECKS=OFF
cmake --build "$runtime/webview-build" --config Release --parallel
cp "$runtime/webview-build/core/libwebview.dylib" "$native/libwebview.dylib"

clang -dynamiclib -fobjc-arc -O2 -mmacosx-version-min=13.0 \
  -Wl,-install_name,@rpath/libdesktop_shell.dylib \
  -framework Cocoa \
  -framework UserNotifications \
  -framework WebKit \
  -framework AVFoundation \
  -framework CoreMedia \
  -framework MediaPlayer \
  "$project_root/native/desktop_shell.m" \
  "$project_root/native/html_snapshot.m" \
  "$project_root/native/music_player.m" \
  -o "$native/libdesktop_shell.dylib"

if [[ ${1:-} != --carte-host ]]; then
  (
    cd "$repo_root"
    clojure -M:dev -m shadow.cljs.devtools.cli --force-spawn release my-agent-runner-desktop
  )
fi

rm -rf "$app"
mkdir -p "$app/Contents/MacOS" "$app/Contents/Frameworks" "$app/Contents/Resources"
cp "$native/libwebview.dylib" "$app/Contents/Frameworks/"
cp "$native/libdesktop_shell.dylib" "$app/Contents/Frameworks/"
cp -L "$openssl_prefix/lib/libcrypto.3.dylib" "$app/Contents/Frameworks/"
cp -L "$openssl_prefix/lib/libssl.3.dylib" "$app/Contents/Frameworks/"
chmod u+w "$app/Contents/Frameworks/libcrypto.3.dylib" \
  "$app/Contents/Frameworks/libssl.3.dylib"
ssl_crypto_path="$(otool -L "$app/Contents/Frameworks/libssl.3.dylib" \
  | awk '/libcrypto\.3\.dylib/{print $1; exit}')"
install_name_tool -id '@rpath/libcrypto.3.dylib' \
  "$app/Contents/Frameworks/libcrypto.3.dylib"
install_name_tool -id '@rpath/libssl.3.dylib' \
  -change "$ssl_crypto_path" '@loader_path/libcrypto.3.dylib' \
  "$app/Contents/Frameworks/libssl.3.dylib"
licenses="$app/Contents/Resources/licenses"
if [[ ${1:-} == --carte-host ]]; then
  mkdir "$licenses"
else
  cp "$repo_root/.runtime/my-agent-runner-macos/ui/main.js" "$app/Contents/Resources/runner-ui.js"
  (
    cd "$repo_root/projects/code-intelligence"
    rm -rf classes
    mkdir classes
    clojure -Srepro -M package.clj "$app/Contents/Resources/intelligence" "$(command -v clj-kondo)" "$server_modules"
  )
  python3 "$repo_root/scripts/package-notices.py" "$licenses" "$app/Contents/Resources/runner-ui.js"
fi
cp "$webview_source/LICENSE" "$licenses/webview-LICENSE"
cp "$openssl_prefix/LICENSE.txt" "$licenses/OpenSSL-LICENSE"
cp "$repo_root/components/my-agent-runner-ui/resources/public/my-agent-runner-ui/styles.css" \
  "$app/Contents/Resources/runner-ui.css"

rm -rf "$iconset"
mkdir -p "$iconset"
while read -r filename size; do
  sips -z "$size" "$size" "$project_root/assets/AppIcon.png" \
    --out "$iconset/$filename" >/dev/null
done <<'SIZES'
icon_16x16.png 16
icon_16x16@2x.png 32
icon_32x32.png 32
icon_32x32@2x.png 64
icon_128x128.png 128
icon_128x128@2x.png 256
icon_256x256.png 256
icon_256x256@2x.png 512
icon_512x512.png 512
icon_512x512@2x.png 1024
SIZES
iconutil -c icns "$iconset" -o "$app/Contents/Resources/AppIcon.icns"

cat > "$app/Contents/Info.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>CFBundleDisplayName</key><string>My Agent Runner</string>
  <key>CFBundleExecutable</key><string>my-agent-runner</string>
  <key>CFBundleIdentifier</key><string>$bundle_identifier</string>
  <key>CFBundleInfoDictionaryVersion</key><string>6.0</string>
  <key>CFBundleIconFile</key><string>AppIcon</string>
  <key>CFBundleName</key><string>My Agent Runner</string>
  <key>CFBundlePackageType</key><string>APPL</string>
  <key>CFBundleShortVersionString</key><string>$app_version</string>
  <key>CFBundleVersion</key><string>$app_version</string>
  <key>LSMinimumSystemVersion</key><string>13.0</string>
  <key>NSHighResolutionCapable</key><true/>
PLIST
if [[ -n ${server_modules:-} || ${1:-} == --carte-host ]]; then
  cat >> "$app/Contents/Info.plist" <<'PLIST'
  <key>CFBundleDocumentTypes</key><array><dict>
    <key>CFBundleTypeName</key><string>My Agent backup</string>
    <key>CFBundleTypeRole</key><string>Viewer</string>
    <key>LSHandlerRank</key><string>Owner</string>
    <key>LSItemContentTypes</key><array><string>com.zihao.my-agent.backup</string></array>
  </dict></array>
  <key>UTExportedTypeDeclarations</key><array><dict>
    <key>UTTypeIdentifier</key><string>com.zihao.my-agent.backup</string>
    <key>UTTypeConformsTo</key><array><string>public.data</string></array>
    <key>UTTypeTagSpecification</key><dict>
      <key>public.filename-extension</key><array><string>mabackup</string></array>
    </dict>
  </dict></array>
PLIST
fi
cat >> "$app/Contents/Info.plist" <<'PLIST'
</dict>
</plist>
PLIST

clang -O2 -mmacosx-version-min=13.0 \
  "$project_root/native/launcher.c" \
  -o "$app/Contents/MacOS/my-agent-runner"
if [[ ${1:-} == --carte-host ]]; then exit 0; fi

(
  cd "$project_root"
  jolt build --signable -m my-agent-runner.desktop -o "$app/Contents/MacOS/my-agent-runner-core"
)
# The companion keeps the eval compiler; it must not be built as closed-world.
(
  cd "$repo_root/components/my-agent-runner"
  jolt build --dev --signable -m my-agent-runner.kernel.main -o "$app/Contents/MacOS/my-agent-kernel"
)
rm -rf "$app/Contents/MacOS/my-agent-kernel.build"
rm -rf "$app/Contents/MacOS/my-agent-runner-core.build"

chmod +x "$app/Contents/MacOS/my-agent-runner" "$app/Contents/MacOS/my-agent-runner-core" \
  "$app/Contents/MacOS/my-agent-kernel"
# jlink writes read-only licenses; xattr follows their sibling symlinks.
chmod -R u+w "$app/Contents/Resources/intelligence/runtime/legal"
if [[ ${1:-} == --desktop ]]; then
  exec bash "$project_root/seal-desktop.sh" "$app" "$app_version" "$bundle_identifier"
fi
find "$app/Contents/Resources/intelligence/runtime" -type f \( -name '*.dylib' -o -path '*/bin/*' \) \
  -exec codesign --force --sign - {} \;
codesign --force --sign - "$app/Contents/Resources/intelligence/clj-kondo"
xattr -cr "$app"

# UserNotifications identifies the process through the signed application
# bundle. Sign nested code first, then seal Info.plist and resources by signing
# the completed bundle. Jolt's --signable output is required because its normal
# EOF-overlay executable cannot pass strict macOS signature validation.
for executable in "$app/Contents/Frameworks/"*.dylib \
                  "$app/Contents/MacOS/my-agent-kernel" \
                  "$app/Contents/MacOS/my-agent-runner"; do
  codesign --force --sign - "$executable"
done
# The launcher execs the Jolt core, so UserNotifications sees the core's audit
# token rather than the launcher. Keep its code identifier equal to the bundle
# identifier; otherwise macOS treats it as an unrelated helper requiring a
# private notification entitlement.
codesign --force --sign - --identifier "$bundle_identifier" \
  "$app/Contents/MacOS/my-agent-runner-core"
codesign --force --sign - "$app"
codesign --verify --deep --strict --verbose=2 "$app"
echo "$app"
