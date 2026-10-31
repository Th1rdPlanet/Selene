#!/usr/bin/env bash
set -euo pipefail
ROOT=$(cd "$(dirname "$0")" && pwd)
EGG="$ROOT/../eggs/egg-mineguard-haproxy.json"
CONFIG="$ROOT/haproxy.cfg"

[[ -f $EGG ]] || { echo "missing egg: $EGG" >&2; exit 1; }
[[ -f $CONFIG ]] || { echo "missing config: $CONFIG" >&2; exit 1; }

image=$(jq -r '.docker_images | to_entries[0].value' "$EGG")
[[ $image =~ ^haproxy:[0-9]+\.[0-9]+\.[0-9]+-alpine@sha256:[0-9a-f]{64}$ ]] || {
  echo "HAProxy image is not pinned by version and digest" >&2; exit 1;
}
[[ $(jq -r '.startup' "$EGG") == 'haproxy -W -db -f /home/container/haproxy.cfg' ]] || {
  echo "HAProxy must run supervised in foreground master-worker mode" >&2; exit 1;
}
if jq -e '.variables[]? | select(.env_variable | test("KEY|TOKEN|SECRET|PASSWORD"))' "$EGG" >/dev/null; then
  echo "HAProxy egg must not contain secret variables" >&2; exit 1
fi

for behavior in \
  'mode tcp' 'acl trusted_mineguard src "${MINEGUARD_INGRESS_CIDRS[*]}"' \
  'tcp-request connection reject unless trusted_mineguard' \
  'bind "0.0.0.0:${SERVER_PORT}" accept-proxy' \
  'server velocity "${BACKEND_HOST}:${BACKEND_PORT}"' 'send-proxy-v2' 'check-send-proxy' \
  'timeout connect "${CONNECT_TIMEOUT}"' 'timeout client "${CLIENT_TIMEOUT}"' 'timeout server "${SERVER_TIMEOUT}"'; do
  grep -Fq "$behavior" "$CONFIG" || { echo "missing runtime behavior: $behavior" >&2; exit 1; }
done
if grep -Eq 'stats[[:space:]]+(enable|uri)|bind[[:space:]]+0\.0\.0\.0:.*stats' "$CONFIG"; then
  echo "public HAProxy stats are forbidden" >&2; exit 1
fi

if command -v docker >/dev/null; then
  docker run --rm -i \
    -e SERVER_PORT=25565 \
    -e BACKEND_HOST=172.18.0.1 \
    -e BACKEND_PORT=25566 \
    -e CONNECT_TIMEOUT=5s \
    -e CLIENT_TIMEOUT=60s \
    -e SERVER_TIMEOUT=60s \
    -e 'MINEGUARD_INGRESS_CIDRS=198.51.100.0/24 2001:db8::/32' \
    "$image" haproxy -c -f /dev/stdin < "$CONFIG"
  missing_allowlist_output=$(docker run --rm -i \
    -e SERVER_PORT=25565 \
    -e BACKEND_HOST=172.18.0.1 \
    -e BACKEND_PORT=25566 \
    -e CONNECT_TIMEOUT=5s \
    -e CLIENT_TIMEOUT=60s \
    -e SERVER_TIMEOUT=60s \
    "$image" haproxy -c -V -f /dev/stdin < "$CONFIG" 2>&1)
  if ! grep -q 'no pattern to match against' <<<"$missing_allowlist_output"; then
    echo "configuration must leave the allowlist non-matching when MineGuard ingress CIDRs are unset" >&2
    exit 1
  fi
fi

echo 'HAProxy egg and runtime configuration validated'
