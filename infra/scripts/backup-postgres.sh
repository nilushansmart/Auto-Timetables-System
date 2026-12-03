#!/usr/bin/env bash
set -euo pipefail

BACKUP_DIR="${BACKUP_DIR:-/backups}"
RETENTION_DAYS="${BACKUP_RETENTION_DAYS:-30}"
PGHOST="${PGHOST:-postgres}"
PGPORT="${PGPORT:-5432}"
PGUSER="${PGUSER:-postgres}"
PGDATABASE="${PGDATABASE:-timetable_db}"

mkdir -p "${BACKUP_DIR}"
TIMESTAMP="$(date +%Y%m%d_%H%M%S)"
DUMP_FILE="${BACKUP_DIR}/${PGDATABASE}_${TIMESTAMP}.dump"
SUM_FILE="${DUMP_FILE}.sha256"

echo "[backup] Starting compressed backup of ${PGDATABASE} on ${PGHOST}:${PGPORT}..."
pg_dump -h "${PGHOST}" -p "${PGPORT}" -U "${PGUSER}" -d "${PGDATABASE}" -Fc -f "${DUMP_FILE}"

if [ ! -s "${DUMP_FILE}" ]; then
  echo "[backup] ERROR: Backup file ${DUMP_FILE} is empty!" >&2
  exit 1
fi

sha256sum "${DUMP_FILE}" > "${SUM_FILE}"
echo "[backup] Created ${DUMP_FILE} ($(du -h "${DUMP_FILE}" | cut -f1))"

# Enforce 30-day retention policy
DELETED_COUNT=$(find "${BACKUP_DIR}" -type f \( -name "*.dump" -o -name "*.sha256" \) -mtime +"${RETENTION_DAYS}" -print -delete | wc -l)
echo "[backup] Retention cleanup (${RETENTION_DAYS}d): removed ${DELETED_COUNT} expired file(s)"
