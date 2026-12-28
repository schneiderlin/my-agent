#!/usr/bin/env bash
# Real native process boundaries: locks, CLI config races, TERM/KILL and restart.
set -euo pipefail
binary="$1"
root="$(mktemp -d)"
pid=""
cleanup() {
  if [ -n "$pid" ] && kill -0 "$pid" 2>/dev/null; then kill -TERM "$pid"; wait "$pid" || true; fi
  for path in "$root"/*/child.pid; do
    if [ -f "$path" ]; then kill -KILL -- "-$(cat "$path")" 2>/dev/null || true; fi
  done
  rm -rf "$root"
}
trap cleanup EXIT
wait_file() {
  local path="$1"
  for _ in {1..200}; do
    if [ -s "$path" ]; then return; fi
    sleep 0.025
  done
  echo "Timed out: $path" >&2; cat "$root"/*/log >&2; exit 1
}
group_live() {
  ps -eo pgid=,stat= | awk -v group="$1" '$1 == group && $2 !~ /^Z/ {found=1} END {exit !found}'
}

"$binary" unit
for scenario in graceful crash; do
  dir="$root/$scenario"
  mkdir -p "$dir/a" "$dir/b"
  "$binary" hold "$dir" >"$dir/log" 2>&1 &
  pid=$!
  wait_file "$dir/ready"
  child="$(cat "$dir/child.pid")"
  if "$binary" lock "$dir" >>"$dir/log" 2>&1; then
    echo 'Second Runner wrongly acquired the user lock' >&2; exit 1
  fi
  test ! -d "$dir/second"
  # A second real run must reject before starting device authorization, even
  # with an empty, different data directory.
  if "$binary" cli "$dir" run --server http://127.0.0.1:9 --data-dir "$dir/second-login" >"$dir/second-login.log" 2>&1; then
    echo 'Second CLI run wrongly started' >&2; exit 1
  fi
  grep -q '"code":"locked"' "$dir/second-login.log" || { cat "$dir/second-login.log" >&2; exit 1; }
  test ! -d "$dir/second-login"
  # Two independent CLI processes must not lose one another's changes.
  "$binary" cli "$dir" directories add "$dir/a" --data-dir "$dir/data" >>"$dir/log" 2>&1 & a=$!
  "$binary" cli "$dir" directories add "$dir/b" --data-dir "$dir/data" >>"$dir/log" 2>&1 & b=$!
  wait "$a"; wait "$b"
  "$binary" check-config "$dir" "$dir/a" "$dir/b"
  for _ in {1..200}; do
    if grep -Fq "$dir/a" "$dir/advertised.edn" && grep -Fq "$dir/b" "$dir/advertised.edn"; then break; fi
    sleep 0.025
  done
  grep -Fq "$dir/a" "$dir/advertised.edn"
  grep -Fq "$dir/b" "$dir/advertised.edn"
  "$binary" cli "$dir" directories remove "$dir/a" --data-dir "$dir/data" >>"$dir/log" 2>&1
  "$binary" check-config "$dir" "$dir/b"
  test -d "$dir/a"
  if [ "$scenario" = graceful ]; then
    kill -TERM "$pid"
    wait "$pid" || true
    pid=""
    if group_live "$child"; then echo 'TERM left live tool processes' >&2; exit 1; fi
    "$binary" recover "$dir" succeeded
  else
    kill -KILL "$pid"
    wait "$pid" || true
    pid=""
    group_live "$child"
    # Must reacquire even while an orphan tool still lives (CLOEXEC). Recovery
    # must fail the missing result, deliver the saved one and never rerun/adopt.
    "$binary" recover "$dir" failed
    group_live "$child"
    kill -TERM -- "-$child"
  fi
done

# A storage error inside a worker must not deadlock in the orderly exit hook.
dir="$root/fatal"
mkdir -p "$dir"
"$binary" fatal "$dir" >"$dir/log" 2>&1 &
pid=$!
for _ in {1..200}; do
  if ! kill -0 "$pid" 2>/dev/null; then break; fi
  sleep 0.025
done
if kill -0 "$pid" 2>/dev/null; then
  echo 'Fatal SQLite write did not terminate promptly' >&2
  kill -KILL "$pid"; wait "$pid" || true; pid=""
  exit 1
fi
status=0
wait "$pid" || status=$?
pid=""
test "$status" -eq 1
"$binary" recover-fatal "$dir"

# Exercise the actual CLI run branch, which exposes no tool execution endpoint.
# Saved test-only credentials stand in for device authorization; the real device
# exchange and TLS transport are covered separately by run-transport-native.sh.
dir="$root/cli"
mkdir -p "$dir/data"
chmod 700 "$dir/data"
printf '{"server":"http://127.0.0.1:9","runner_id":"existing-id","token":"test-only"}' > "$dir/data/credentials.json"
chmod 600 "$dir/data/credentials.json"
"$binary" cli "$dir" run --server http://127.0.0.1:9 --data-dir "$dir/data" >"$dir/log" 2>&1 &
pid=$!
for _ in {1..200}; do
  if grep -q '"event":"runner-started"' "$dir/log"; then break; fi
  sleep 0.025
done
grep -q '"event":"runner-started"' "$dir/log"
kill -TERM "$pid"
wait "$pid" || true
pid=""
"$binary" lock "$dir"
echo 'Native runtime: singleton, config updates, TERM cleanup, crash/fatal recovery and CLI passed.'
