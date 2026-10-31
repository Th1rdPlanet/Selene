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

runtime=$(SERVER_PORT=25565 BACKEND_HOST=172.18.0.1 BACKEND_PORT=25566 \
  CONNECT_TIMEOUT=5s CLIENT_TIMEOUT=60s SERVER_TIMEOUT=60s \
  envsubst < "$CONFIG")
for behavior in \
  'mode tcp' 'bind 0.0.0.0:25565 accept-proxy' \
  'server velocity 172.18.0.1:25566' 'send-proxy-v2' 'check-send-proxy' \
  'timeout connect 5s' 'timeout client 60s' 'timeout server 60s'; do
  [[ $runtime == *"$behavior"* ]] || { echo "missing runtime behavior: $behavior" >&2; exit 1; }
done
if grep -Eq 'stats[[:space:]]+(enable|uri)|bind[[:space:]]+0\.0\.0\.0:.*stats' <<<"$runtime"; then
  echo "public HAProxy stats are forbidden" >&2; exit 1
fi

if command -v docker >/dev/null; then
  printf '%s\n' "$runtime" | docker run --rm -i "$image" haproxy -c -f /dev/stdin
fi

echo 'HAProxy egg and runtime configuration validated'
