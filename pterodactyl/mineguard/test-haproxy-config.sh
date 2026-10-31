#!/usr/bin/env bash
set -euo pipefail
ROOT=$(cd "$(dirname "$0")" && pwd)
EGG="$ROOT/../eggs/egg-mineguard-haproxy.json"
CONFIG="$ROOT/haproxy.cfg"
INGRESS_IPS="$ROOT/mineguard-ingress-ips.txt"

[[ -f $EGG ]] || { echo "missing egg: $EGG" >&2; exit 1; }
[[ -f $CONFIG ]] || { echo "missing config: $CONFIG" >&2; exit 1; }
[[ -f $INGRESS_IPS ]] || { echo "missing ingress source list: $INGRESS_IPS" >&2; exit 1; }
python3 - "$INGRESS_IPS" <<'PY'
import ipaddress,sys
with open(sys.argv[1]) as source:
    addresses=[line.strip() for line in source if line.strip()]
if not addresses or len(addresses)!=len(set(addresses)):
    raise SystemExit("ingress source list must contain unique addresses")
for address in addresses:
    if not ipaddress.ip_address(address).is_global:
        raise SystemExit(f"ingress source is not globally routable: {address}")
PY

image=$(jq -r '.docker_images | to_entries[] | select(.value | test("@sha256:")) | .value' "$EGG")
[[ $image =~ ^haproxy:[0-9]+\.[0-9]+\.[0-9]+-alpine@sha256:[0-9a-f]{64}$ ]] || {
  echo "HAProxy image is not pinned by version and digest" >&2; exit 1;
}
[[ $(jq -r '.docker_images["MineGuard HAProxy 3.2.7 (Pterodactyl STARTUP)"]' "$EGG") == "localhost/mineguard-haproxy:3.2.7-pterodactyl" ]] || {
  echo "Pterodactyl-compatible image tag is missing" >&2; exit 1;
}
[[ $(jq -r '.startup' "$EGG") == 'haproxy -W -db -f /home/container/haproxy.cfg' ]] || {
  echo "HAProxy must run supervised in foreground master-worker mode" >&2; exit 1;
}
if jq -e '.variables[]? | select(.env_variable | test("KEY|TOKEN|SECRET|PASSWORD"))' "$EGG" >/dev/null; then
  echo "HAProxy egg must not contain secret variables" >&2; exit 1
fi

for behavior in \
  'mode tcp' 'acl trusted_mineguard src -f /home/container/mineguard-ingress-ips.txt' \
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
  docker run --rm -i --network none \
    -v "$ROOT:/home/container:ro" \
    -e SERVER_PORT=25565 \
    -e BACKEND_HOST=172.18.0.1 \
    -e BACKEND_PORT=25566 \
    -e CONNECT_TIMEOUT=5s \
    -e CLIENT_TIMEOUT=60s \
    -e SERVER_TIMEOUT=60s \
    "$image" haproxy -c -f /home/container/haproxy.cfg
fi

echo 'HAProxy egg and runtime configuration validated'
