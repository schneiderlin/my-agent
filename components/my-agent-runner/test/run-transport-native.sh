#!/usr/bin/env bash
# Isolated real HTTPS/WSS: no external accounts, service changes or trust changes.
set -euo pipefail
binary="$1"
root="$(mktemp -d)"
pid=""
cleanup() {
  if [ -n "$pid" ]; then kill "$pid" 2>/dev/null || true; wait "$pid" 2>/dev/null || true; fi
  rm -rf "$root"
}
trap cleanup EXIT
openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj /CN=localhost \
  -addext 'subjectAltName=DNS:localhost' -keyout "$root/key.pem" -out "$root/cert.pem" >/dev/null 2>&1
mkdir -p "$root/home/.agents/skills/local-test"
printf 'local context' > "$root/AGENTS.md"
printf '\001\002\003' > "$root/image.png"
printf -- '---\nname: local-test\ndescription: local data\n---\n' > "$root/home/.agents/skills/local-test/SKILL.md"
node test/transport-peer.cjs "$root" >"$root/peer.log" 2>&1 & pid=$!
for _ in {1..100}; do [ -s "$root/origin" ] && break; sleep 0.02; done
[ -s "$root/origin" ] || { cat "$root/peer.log" >&2; exit 1; }
"$binary" untrusted "$root" "$(cat "$root/origin")"
if ! SSL_CERT_FILE="$root/cert.pem" "$binary" transport "$root" "$(cat "$root/origin")"; then
  cat "$root/peer.log" >&2; exit 1
fi
if ! SSL_CERT_FILE="$root/cert.pem" "$binary" frame-errors "$root" "$(cat "$root/origin")"; then
  cat "$root/peer.log" >&2; exit 1
fi
