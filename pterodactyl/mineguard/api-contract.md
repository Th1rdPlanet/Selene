# MineGuard API contract used by VanillaLand

Prior implementation notes record observations on 2026-10-31 against `https://mineguard.pro/api/v1`, with secrets redacted. This session did not independently verify authenticated API behavior.

| Capability | Contract |
| --- | --- |
| Authentication | `Authorization: Bearer $MINEGUARD_API_KEY` |
| List networks | `GET /networks` |
| List domains | `GET /networks/{network_id}/domains` |
| Create domain/alias object | `POST /networks/{network_id}/domains`; empty payload returns `422` with required `domain` |
| List backends | `GET /networks/{network_id}/backends` |
| Create backend | `POST /networks/{network_id}/backends`; empty payload returns `422` with required `ip` and `port` |
| Attack history/read signal | `GET /networks/{network_id}/attacks` |
| Authoritative filter egress addresses | `GET https://mineguard.pro/api/filter-ips` or `/api/filter-ips/txt` |

The public API documentation states that Proxy Protocol v2 is enabled in backend settings and that the filter IP feed is the authoritative firewall source. It does not expose backend update field names in the unauthenticated documentation. The rollout therefore requires readback of the created backend/settings before DNS and firewall cutover. MineGuard CAPTCHA is intentionally disabled; Selene remains the sole CAPTCHA and authentication layer.

The public documentation at `https://mineguard.pro/docs` describes MineGuard's network filtering but does not publish ingress peer addresses. Its `https://mineguard.pro/api/filter-ips` feed is documented as the authoritative **filter egress** list, not the ingress peer allowlist; do not reuse it for HAProxy's trusted source ACL. Supply `MINEGUARD_INGRESS_CIDRS` only after obtaining and verifying MineGuard's ingress CIDRs. HAProxy rejects connections when this required variable is unset, and checks the TCP peer address in `tcp-request connection` before trusting the Proxy Protocol source address.

The public API page (`https://mineguard.pro/docs/api`) directs users to an authenticated API reference, while its public examples show `/api/...` routes rather than `/api/v1/...`. The existing `/api/v1/networks/{id}/attacks` route and response fields are recorded from the prior implementation's contract notes but were not independently verified in this session. This session did not authenticate to the API reference. The existing client's `Bearer` scheme also remains unverified. Do not infer the attack response schema or any mitigation/CAPTCHA mutation API, and do not send mutations. Fresh rotated credentials are required for an authenticated contract check.

Current identifiers:

- network: `4766` (`vanillaland`)
- verified domain object: `3103` (`vanillaland.fun`)
- required playable hostname: `play.vanillaland.fun`
