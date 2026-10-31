#!/usr/bin/env bash
set -euo pipefail

: "${MINEGUARD_API_KEY:?MINEGUARD_API_KEY is required}"
BASE=${MINEGUARD_API_BASE:-https://mineguard.pro/api/v1}
NETWORK_ID=${MINEGUARD_NETWORK_ID:-4766}
DOMAIN_ID=${MINEGUARD_DOMAIN_ID:-3103}
PLAY_HOST=${MINEGUARD_PLAY_HOST:-play.vanillaland.fun}
CAPTCHA=${MINEGUARD_CAPTCHA_ENTITLED:-}
CURL=${CURL_BIN:-curl}
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT

request() {
  local method=$1 url=$2 body=${3:-}
  local args=(-sS -X "$method" --connect-timeout 8 --max-time 20 -o "$TMP/body" -D "$TMP/headers"
    -H "Authorization: Bearer $MINEGUARD_API_KEY" -H 'Accept: application/json')
  if [[ -n $body ]]; then
    args+=(-H 'Content-Type: application/json' --data "$body")
  fi
  "$CURL" "${args[@]}" "$url"
  awk 'NR==1 {gsub(/\r/,"",$2); print $2}' "$TMP/headers"
}

status=$(request POST "$BASE/networks/$NETWORK_ID/backends" '{}')
if [[ $status != 422 ]]; then
  echo 'backend write permission is required' >&2
  exit 1
fi
python3 - "$TMP/body" <<'PY'
import json,sys
d=json.load(open(sys.argv[1]))
fields=set(d.get("errors",{}))
if not {"ip","port"}.issubset(fields):
    raise SystemExit("backend validation contract does not expose required ip/port fields")
PY

status=$(request GET "$BASE/networks/$NETWORK_ID/domains")
[[ $status == 200 ]] || { echo 'domain read permission is required' >&2; exit 1; }
set +e
root_domain=$(python3 - "$TMP/body" "$DOMAIN_ID" "$PLAY_HOST" <<'PY'
import json,sys
d=json.load(open(sys.argv[1])); domain_id=int(sys.argv[2]); play=sys.argv[3]
for item in d.get("data",[]):
    if item.get("id")==domain_id and item.get("status")=="verified":
        names={item.get("domain"),*item.get("aliases",[])}
        if play in names: raise SystemExit(0)
        print(item.get("domain","")); raise SystemExit(2)
raise SystemExit(1)
PY
)
domain_result=$?
set -e
if (( domain_result == 2 )); then
  status=$(request GET "$BASE/networks/$NETWORK_ID/domains/$DOMAIN_ID/aliases")
  [[ $status == 200 ]] || { echo "$PLAY_HOST is not verified" >&2; exit 1; }
  python3 - "$TMP/body" "$root_domain" "$PLAY_HOST" <<'PY'
import json,sys
d=json.load(open(sys.argv[1])).get("data",{}); root=sys.argv[2]; play=sys.argv[3]
valid_subdomain=bool(root) and play.endswith("."+root) and play!=root
if not (valid_subdomain and d.get("domain")==root and d.get("quota",{}).get("unlimited") is True):
    raise SystemExit(f"{play} is not verified")
PY
elif (( domain_result != 0 )); then
  echo "$PLAY_HOST is not verified" >&2
  exit 1
fi

if [[ $CAPTCHA != true ]]; then
  echo 'CAPTCHA entitlement is required (set MINEGUARD_CAPTCHA_ENTITLED=true only after panel confirmation)' >&2
  exit 1
fi

status=$(request GET 'https://mineguard.pro/api/filter-ips')
[[ $status == 200 ]] || { echo 'authoritative egress ranges are required' >&2; exit 1; }
python3 - "$TMP/body" <<'PY'
import ipaddress,json,sys
values=json.load(open(sys.argv[1]))
if not values: raise SystemExit("authoritative egress ranges are required")
for value in values: ipaddress.ip_address(value)
PY

printf 'prerequisites satisfied: network=%s domain=%s host=%s egress_source=%s\n' \
  "$NETWORK_ID" "$DOMAIN_ID" "$PLAY_HOST" 'https://mineguard.pro/api/filter-ips'
