#!/usr/bin/env bash
set -euo pipefail

# Run with a freshly built native test binary; all databases are disposable.
binary="$1"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

"$binary" unit
"$binary" seed "$tmp/executions.sqlite"
"$binary" resume "$tmp/executions.sqlite"
"$binary" verify "$tmp/executions.sqlite"

for phase in accept result ack; do
  db="$tmp/$phase.sqlite"
  cp "$tmp/executions.sqlite" "$db"
  set +e
  "$binary" write-failure "$db" "$phase" >"$tmp/failure.log" 2>&1
  status=$?
  set -e
  if [[ "$status" != 1 || -e "$db.continued" ]]; then
    cat "$tmp/failure.log"
    echo "SQLite $phase write failure did not terminate before continuation" >&2
    exit 1
  fi
  "$binary" verify-write-failure "$db" "$phase"
done
echo "Native cross-process persistence and fatal-write checks passed."
