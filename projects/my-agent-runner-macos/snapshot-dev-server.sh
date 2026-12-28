#!/usr/bin/env bash
# Freeze the development JVM classpath before an offline Desktop cutover.
set -euo pipefail
dest=${1:?Specify a new server program directory}
umask 077
mkdir "$dest"
dest=$(cd "$dest" && pwd -P)
cd "$(dirname "$0")/../my-agent-missionary"
classpath=$(clojure -Spath -M:baml)
IFS=: read -r -a entries <<< "$classpath"
for i in "${!entries[@]}"; do
  entry=${entries[i]}
  [[ $entry != src || -e $entry ]] || continue
  name=$i
  if [[ -f $entry ]]; then name=$i.jar; fi
  cp -cRL "$entry" "$dest/$name"
  printf '%s\n' "$name" >> "$dest/classpath"
done
