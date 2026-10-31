#!/usr/bin/env bash
set -euo pipefail

ROOT=$(cd "$(dirname "$0")" && pwd)
IMAGE=localhost/mineguard-haproxy:3.2.7-pterodactyl
TEST_CONTAINER=mineguard-haproxy-runtime-test
TMP=$(mktemp -d)
trap 'docker rm -f "$TEST_CONTAINER" >/dev/null 2>&1 || true; rm -rf "$TMP"' EXIT

docker build --pull=false -t "$IMAGE" -f "$ROOT/Dockerfile" "$ROOT"

docker run --rm --network none \
  -v "$ROOT:/home/container:ro" \
  -e STARTUP='haproxy -c -f /home/container/haproxy.cfg' \
  -e SERVER_PORT=25000 \
  -e BACKEND_HOST=172.18.0.1 \
  -e BACKEND_PORT=38291 \
  -e CONNECT_TIMEOUT=5s \
  -e CLIENT_TIMEOUT=10m \
  -e SERVER_TIMEOUT=10m \
  "$IMAGE"

cat > "$TMP/haproxy.cfg" <<'EOF'
global
    log stdout format raw local0

defaults
    log global
    mode tcp
    timeout connect 1s
    timeout client 2s
    timeout server 2s

frontend guarded
    acl trusted src -f /home/container/trusted-ips.txt
    tcp-request connection reject unless trusted
    bind 0.0.0.0:25000 accept-proxy
    default_backend sink

backend sink
    server sink 127.0.0.1:25001 send-proxy-v2
EOF
printf '192.0.2.10\n' > "$TMP/trusted-ips.txt"
chmod 0755 "$TMP"

docker run -d --name "$TEST_CONTAINER" --network none \
  -v "$TMP:/home/container:ro" \
  -e STARTUP='haproxy -W -db -f /home/container/haproxy.cfg' \
  "$IMAGE" >/dev/null

for _ in $(seq 1 20); do
  if docker logs "$TEST_CONTAINER" 2>&1 | grep -q 'Loading success'; then break; fi
  sleep 0.25
done
docker logs "$TEST_CONTAINER" 2>&1 | grep -q 'Loading success' || {
  docker logs "$TEST_CONTAINER" >&2
  echo "HAProxy did not start through Pterodactyl STARTUP" >&2
  exit 1
}

docker exec -d "$TEST_CONTAINER" /bin/sh -c 'nc -l -p 25001 > /tmp/backend-hit'
sleep 0.25
docker exec "$TEST_CONTAINER" /bin/sh -c \
  "printf '\\r\\n\\r\\n\\000\\r\\nQUIT\\n\\021\\021\\000\\014\\300\\000\\002\\012\\177\\000\\000\\001\\303\\050\\232\\051' | nc -w 1 127.0.0.1 25000 || true"
sleep 0.25
if docker exec "$TEST_CONTAINER" /bin/sh -c 'test -s /tmp/backend-hit'; then
  echo "untrusted TCP peer with a spoofed trusted PROXY header reached the backend" >&2
  exit 1
fi

echo "Pterodactyl STARTUP runtime passed; untrusted TCP peer rejected before backend forwarding"
