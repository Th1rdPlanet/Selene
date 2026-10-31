#!/usr/bin/env bash
set -euo pipefail

ROOT=$(cd "$(dirname "$0")" && pwd)
CHECK="$ROOT/check-prerequisites.sh"
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT

failures=0
expect_failure() {
  local name=$1 expected=$2
  shift 2
  set +e
  output=$("$@" 2>&1)
  status=$?
  set -e
  if (( status == 0 )) || [[ $output != *"$expected"* ]]; then
    printf 'FAIL %s: status=%s output=%s\n' "$name" "$status" "$output"
    failures=$((failures + 1))
  else
    printf 'PASS %s\n' "$name"
  fi
}

write_curl_fixture() {
  local mode=$1
  cat > "$TMP/curl" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
method=GET output= headers= url=
while (($#)); do
  case "$1" in
    -X) method=$2; shift 2 ;;
    -o) output=$2; shift 2 ;;
    -D) headers=$2; shift 2 ;;
    -H|--data) shift 2 ;;
    --connect-timeout|--max-time|-w) shift 2 ;;
    http*) url=$1; shift ;;
    *) shift ;;
  esac
done
status=200 body='{}'
if [[ $method == POST && $url == */backends ]]; then
  if [[ $FIXTURE_MODE == read_only ]]; then status=403; body='{"message":"forbidden"}'
  else status=422; body='{"errors":{"ip":["required"],"port":["required"]}}'; fi
elif [[ $method == GET && $url == */domains ]]; then
  body='{"data":[{"id":3103,"domain":"vanillaland.fun","aliases":[],"status":"verified"}]}'
elif [[ $method == GET && $url == */domains/3103/aliases ]]; then
  if [[ $FIXTURE_MODE == no_alias ]]; then body='{"data":{"domain":"vanillaland.fun","aliases":[],"quota":{"unlimited":false}}}'
  else body='{"data":{"domain":"vanillaland.fun","aliases":[],"quota":{"unlimited":true}}}'; fi
elif [[ $method == GET && $url == */filter-ips ]]; then
  if [[ $FIXTURE_MODE == no_ranges ]]; then body='[]'; else body='["203.0.113.10"]'; fi
fi
[[ -n $headers ]] && printf 'HTTP/2 %s\r\ncontent-type: application/json\r\n\r\n' "$status" > "$headers"
[[ -n $output ]] && printf '%s' "$body" > "$output" || printf '%s' "$body"
EOF
  chmod +x "$TMP/curl"
  export FIXTURE_MODE=$mode
}

expect_failure missing_key 'MINEGUARD_API_KEY is required' env -u MINEGUARD_API_KEY "$CHECK"

for case_name in read_only no_alias no_captcha no_ranges; do
  write_curl_fixture "$case_name"
  case "$case_name" in
    read_only) expected='backend write permission is required' ;;
    no_alias) expected='play.vanillaland.fun is not verified' ;;
    no_captcha) expected='CAPTCHA entitlement is required' ;;
    no_ranges) expected='authoritative egress ranges are required' ;;
  esac
  captcha=true
  [[ $case_name == no_captcha ]] && captcha=false
  expect_failure "$case_name" "$expected" env MINEGUARD_API_KEY='test-secret-value' MINEGUARD_CAPTCHA_ENTITLED="$captcha" CURL_BIN="$TMP/curl" "$CHECK"
done

write_curl_fixture pass
output=$(env MINEGUARD_API_KEY='test-secret-value' MINEGUARD_CAPTCHA_ENTITLED=true CURL_BIN="$TMP/curl" "$CHECK" 2>&1)
if [[ $output == *test-secret-value* ]]; then
  printf 'FAIL secret_redaction: key appeared in output\n'
  failures=$((failures + 1))
else
  printf 'PASS secret_redaction\n'
fi
if [[ $output != *'prerequisites satisfied'* ]]; then
  printf 'FAIL pass_fixture: %s\n' "$output"
  failures=$((failures + 1))
else
  printf 'PASS pass_fixture\n'
fi

exit "$failures"
