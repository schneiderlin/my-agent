#!/usr/bin/env bash
set -euo pipefail
project=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$project/../.." && pwd)
cd "$root"
[[ $(uname -m) == arm64 ]]
relay="$root/.runtime/baml-relay"
bridge="$relay/classes/native/macos-aarch64/libbridge_java.dylib"
diff -qr components/baml-relay/baml_src "$relay/project/baml_src" || {
  echo 'Refresh the matching SDK with projects/my-agent-missionary/build-baml.sh' >&2; exit 1;
}
lipo -verify_arch arm64 "$bridge"
work="$project/.runtime/desktop-server"
server="$work/server"
rm -rf "$work"
mkdir -p "$server/lib" "$server/public/js" "$work/classes"
cp "${SYNAPSE_BAML_FORK_ROOT:-$root/../baml}/LICENSE" "$server/BAML-LICENSE"
(
  cd projects/my-agent-missionary
  cp=$(clojure -Sdeps '{:paths []}' -Spath -M:baml)
  java -XX:TieredStopAtLevel=1 -Dclojure.compile.path="$work/classes" -cp "$work/classes:$cp" \
    clojure.lang.Compile com.zihao.my-agent-missionary.desktop
  jar cf "$server/lib/desktop.jar" -C "$work/classes" .
  classpath=lib/desktop.jar
  IFS=: read -r -a entries <<< "$cp"
  for i in "${!entries[@]}"; do
    entry=${entries[i]}
    name="lib/$i.jar"
    if [[ -d $entry ]]; then
      jar cf "$server/$name" -C "$entry" .
      # Load the signed bridge directly from Frameworks instead of extracting code.
      if [[ $entry -ef "$relay/classes" ]]; then zip -qd "$server/$name" 'native/*'; fi
    else
      cp "$entry" "$server/$name"
      printf '%s %s\n' "$name" "${entry##*/}" >> "$server/jvm-libraries.txt"
    fi
    classpath+=":$name"
  done
  printf '%s\n' '-XX:TieredStopAtLevel=1' '-Dmy-agent.desktop-resources=..' '-cp' "$classpath" clojure.main -m com.zihao.my-agent-missionary.desktop > "$server/server.args"
)
for build in my-agent-web-rf2 my-agent-articles; do
  clojure -M:dev -m shadow.cljs.devtools.cli --force-spawn \
    --config-merge "{:output-dir \"$work/$build\"}" release "$build"
  test -s "$work/$build/main.js"
done
for brick in bases/my-agent-web components/my-agent-{classic,graphite,minimal}-ui components/re-frame-{component,playbook,workspace} components/math-rendering; do
  rsync -a --exclude js/ --exclude articles/ --exclude articles-assets/ "$brick/resources/public/" "$server/public/"
done
cp node_modules/mermaid/dist/mermaid.min.js "$server/public/"
cp -R "$work/my-agent-web-rf2" "$server/public/js/"
(cd projects/my-agent-articles && clojure -M -m com.zihao.my-agent-articles.export \
  "$server/public" "$root/content/my-agent/articles" "$work/my-agent-articles")
grep -Fq 'globalThis.MyAgentStylex = bridge' "$server/public/styles/my-agent-stylex.js"
python3 scripts/package-notices.py --desktop "$server/licenses" \
  "$server/public/js/my-agent-web-rf2/main.js" "$server/public/articles-assets/main.js"
cp "$bridge" "$work/"
