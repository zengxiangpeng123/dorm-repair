#!/usr/bin/env bash
set -euo pipefail

: "${DB_HOST:?DB_HOST required}"
: "${DB_PORT:=3306}"
: "${MIGRATION_DB_USER:=${DB_USER:?DB_USER or MIGRATION_DB_USER required}}"
: "${MIGRATION_DB_PASSWORD:=${DB_PASSWORD:?DB_PASSWORD or MIGRATION_DB_PASSWORD required}}"
: "${DB_NAME:=dorm_repair}"

MYSQL_CNF="$(mktemp)"
trap 'rm -f "$MYSQL_CNF"' EXIT
chmod 600 "$MYSQL_CNF"
printf '[client]\nhost=%s\nport=%s\nuser=%s\npassword=%s\n' "$DB_HOST" "$DB_PORT" "$MIGRATION_DB_USER" "$MIGRATION_DB_PASSWORD" > "$MYSQL_CNF"

MYSQL=(mysql --defaults-extra-file="$MYSQL_CNF" --default-character-set=utf8mb4 "$DB_NAME")
SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
MIGRATIONS_DIR="${MIGRATIONS_DIR:-$SCRIPT_DIR/../../app/server/src/main/resources/db/migrations}"
FROM_SPLIT_SCHEMA="${FROM_SPLIT_SCHEMA:-0}"

if [ ! -d "$MIGRATIONS_DIR" ]; then
  echo "migration directory not found: $MIGRATIONS_DIR" >&2
  exit 1
fi

echo "waiting for database $DB_HOST/$DB_NAME"
for attempt in $(seq 1 60); do
  if mysqladmin --defaults-extra-file="$MYSQL_CNF" ping --silent >/dev/null 2>&1; then
    break
  fi
  if [ "$attempt" -eq 60 ]; then
    echo "database did not become ready" >&2
    exit 1
  fi
  sleep 2
done

# Legacy upgrades must start from the pre-split t_user schema.
# Refuse to silently skip a migration because the target is a fresh split schema.
legacy_user_count="$("${MYSQL[@]}" --batch --skip-column-names -e "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='t_user'")"
if [ "$FROM_SPLIT_SCHEMA" = "1" ]; then
  split_count="$("${MYSQL[@]}" --batch --skip-column-names -e "SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_TYPE='BASE TABLE' AND TABLE_NAME IN ('t_student','t_worker','t_admin','t_work_order','t_ai_review_task')")"
  if [ "$split_count" != "5" ]; then
    echo "expected an initialized split schema with the AI audit table" >&2
    exit 1
  fi
elif [ "$legacy_user_count" = "0" ]; then
  echo "legacy t_user not found. For an existing split database set FROM_SPLIT_SCHEMA=1. For a new database use schema.sql." >&2
  exit 1
fi

"${MYSQL[@]}" <<'SQL'
CREATE TABLE IF NOT EXISTS t_schema_migration (
  version     VARCHAR(100) NOT NULL,
  checksum    CHAR(64)     NOT NULL,
  applied_at  DATETIME     NOT NULL,
  PRIMARY KEY (version)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='已执行的数据库迁移';
SQL

for migration in "$MIGRATIONS_DIR"/*.sql; do
  [ -f "$migration" ] || continue
  version="$(basename "$migration")"
  checksum="$(sha256sum "$migration" | awk '{print $1}')"
  recorded="$("${MYSQL[@]}" --batch --skip-column-names -e     "SELECT checksum FROM t_schema_migration WHERE version='$version'")"
  if [ -n "$recorded" ]; then
    if [ "$recorded" != "$checksum" ]; then
      echo "migration checksum changed after execution: $version" >&2
      exit 1
    fi
    echo "skip $version (already applied)"
    continue
  fi
  if [[ "$FROM_SPLIT_SCHEMA" = "1" && "$version" < "20261204_" ]]; then
    continue
  fi
  echo "applying $version"
  "${MYSQL[@]}" < "$migration"
  "${MYSQL[@]}" -e     "INSERT INTO t_schema_migration(version,checksum,applied_at) VALUES('$version','$checksum',NOW())"
done

echo "migrations complete"
