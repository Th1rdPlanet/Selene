# MineGuard API contract used by VanillaLand

Observed on 2026-10-31 against `https://mineguard.pro/api/v1` with secrets redacted.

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

Current identifiers:

- network: `4766` (`vanillaland`)
- verified domain object: `3103` (`vanillaland.fun`)
- required playable hostname: `play.vanillaland.fun`
