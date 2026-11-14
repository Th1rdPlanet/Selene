#!/usr/bin/env bash
# Import migration/selene-export.db (SQLite) into Selene MariaDB.
#
# Usage:
#   import.sh <sqlite-file> <mysql-host> <mysql-user> <mysql-db> [--dry-run]
#   MYSQL_PWD=... ./import.sh selene-export.db 172.18.0.1 root s1_selene
#
# Existing rows are never overwritten: account rows only fill empty
# password_hash (migrated accounts land before the player registers on
# the new server); TOTP/recovery rows are inserted only when absent.
set -euo pipefail

SQLITE="$1"; HOST="$2"; USER="$3"; DB="$4"; DRY="${5:-}"

command -v sqlite3 >/dev/null || { echo "need sqlite3"; exit 1; }
command -v mysql >/dev/null || { echo "need mysql client"; exit 1; }

sql() { sqlite3 -batch "$SQLITE" "$1"; }

# Build one SQL batch from the three selene_* tables.
mysql_sql() {
  sql "SELECT 'INSERT IGNORE INTO selene_accounts (name,password_hash,premium,trusted_ip,trusted_until) VALUES (' ||
       quote(name) || ',' || quote(password_hash) || ',' || premium || ','''',''0'');' FROM selene_accounts WHERE password_hash <> '';"
  sql "SELECT 'INSERT IGNORE INTO selene_totp (name,encryption_version,nonce,ciphertext,last_step,created_at) VALUES (' ||
       quote(name) || ',' || encryption_version || ',' || quote(nonce) || ',' || quote(ciphertext) || ',' || last_step || ',' || created_at || ');' FROM selene_totp;"
  sql "SELECT 'INSERT IGNORE INTO selene_recovery_codes (name,code_hash,created_at) VALUES (' ||
       quote(name) || ',' || quote(code_hash) || ',' || created_at || ');' FROM selene_recovery_codes;"
}

echo "== source counts =="
sql "SELECT 'accounts: '||COUNT(*) FROM selene_accounts WHERE password_hash <> '';"
sql "SELECT 'totp:     '||COUNT(*) FROM selene_totp;"
sql "SELECT 'recovery: '||COUNT(*) FROM selene_recovery_codes;"

if [ "$DRY" = "--dry-run" ]; then
  echo "== dry run, first statements =="
  mysql_sql | head -5
  exit 0
fi

mysql_sql | mysql -h "$HOST" -u "$USER" "$DB"
echo "== done =="
