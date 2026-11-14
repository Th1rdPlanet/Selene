# Selene migration ops

Two moving pieces, both temporary by design.

## 1. Old server: `selene-migration.jar`

Lives in `plugins/` next to AuthMe. While AuthMe still authenticates players,
the plugin:

- captures the plaintext password at `/login`, `/register`,
  `/changepassword` — verifies it through `AuthMeApi.checkPassword`, rehashes
  with Argon2id (`m=19456,t=2,p=4`, same as `backend/policy.password_*`) and
  upserts `selene_accounts` rows into `plugins/SeleneMigration/selene-export.db`;
- `/s2fa` enrolls TOTP: QR map + manual secret, 20-byte SHA-1 secret,
  XChaCha20-Poly1305 sealed with `SELENE_TOTP_MASTER_KEY` (set in
  `plugins/SeleneMigration/config.yml`), writes `selene_totp` +
  `selene_recovery_codes` in the same SQLite file — identical wire format to
  `backend/src/totp.rs`.

Plaintext never persists; only Argon2id PHC strings land in the export file.

Rebuild: `migration/build.sh` → `migration/build/libs/selene-migration.jar`.
Self-test: `migration/selftest.sh` (RFC 6238 vectors, HChaCha/XChaCha,
Argon2 PHC, SQLite roundtrip; PHP cross-checks when `php` is present).

## 2. Cutover: export → production MariaDB

```bash
# on the azuriom/pterodactyl host (81.30.105.141) or anywhere with
# sqlite3 + mysql client and access to 172.18.0.1:3306
MYSQL_PWD='...' migration/export/import.sh selene-export.db \
    172.18.0.1 <db-user> s1_selene --dry-run
MYSQL_PWD='...' migration/export/import.sh selene-export.db \
    172.18.0.1 <db-user> s1_selene
```

All inserts are `INSERT IGNORE` — existing production rows always win; the
import only fills names that don't exist yet. Safe to run repeatedly while
the old server keeps capturing; the file is WAL-mode SQLite, copy
`selene-export.db` + `-wal` together (or run `PRAGMA wal_checkpoint` first).

Backup before first import: `mysqldump s1_selene selene_accounts selene_totp
selene_recovery_codes > selene-backup-$(date +%F).sql`.

After cutover + soak time: `plugman unload selene-migration` / remove the jar
and `plugins/SeleneMigration/` — including `config.yml` which contains the
TOTP master key.

## 3. Azuriom: `plugins/selene`

Game-credential login for the site, bidirectional account sync.

Routes (prefix `/selene`):

| Route | Purpose |
|---|---|
| `GET/POST /selene/login` | sign in with MC nick + game password |
| `GET/POST /selene/login/totp` | second step when the account has game 2FA |
| `GET/POST /selene/link` | link current site user ↔ game account (game password + TOTP proof) |
| `POST /selene/unlink` | remove link |
| `GET /admin/selene` | connectivity / link stats |

Behavior:

- Login verifies `password_verify()` against `selene_accounts.password_hash`
  (Argon2id PHC). If `selene_totp` exists → code or recovery code required;
  codes are consumed exactly like the backend (CAS `last_step`, delete on
  recovery use).
- First game login auto-provisions a site user (no e-mail, random password)
  and links it. If a site user with the same name exists, the accounts are
  linked — the game password was just proven.
- Site registration with an MC-valid name creates the game account +
  link — but only when no game account exists (claim protection: existing
  accounts can only be linked via `/selene/link` with the game password).
- Site password change / password reset resyncs the game hash for linked
  users (`updatePassword` only — links are proof of ownership).

Config via `.env` (all `SELENE_*`): DB host/port/name + least-privilege user
`azuriom_selene` (SELECT,INSERT,UPDATE on `selene_accounts`; SELECT,UPDATE on
`selene_totp`; SELECT,DELETE on `selene_recovery_codes`) and
`SELENE_TOTP_MASTER_KEY` = backend's key (base64).

Enable/disable: edit `plugins/plugins.json`, then
`php artisan optimize:clear`. Table: `selene_links` (migration in
`plugins/selene/database/migrations/`).
