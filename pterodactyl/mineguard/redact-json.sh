#!/usr/bin/env bash
set -euo pipefail
python3 -c '
import ipaddress,json,re,sys

SENSITIVE={"authorization","api_key","apikey","token","secret","password","backend_ip","origin_ip","ip"}
def redact(value,key=""):
    if key.lower() in SENSITIVE:
        return "[REDACTED]"
    if isinstance(value,dict):
        return {k:redact(v,k) for k,v in value.items()}
    if isinstance(value,list):
        return [redact(v,key) for v in value]
    if isinstance(value,str):
        if value.startswith("Bearer ") or value.startswith("mg_"):
            return "[REDACTED]"
        try:
            ipaddress.ip_address(value)
            return "[REDACTED-IP]"
        except ValueError:
            return re.sub(r"mg_[A-Za-z0-9_-]+","[REDACTED]",value)
    return value

print(json.dumps(redact(json.load(sys.stdin)),ensure_ascii=False,sort_keys=True))
'
