#!/usr/bin/env bash
set -euo pipefail

if [ $# -lt 1 ]; then
  echo "Usage: $0 <path-to-dump-file> [target-db-name]" >&2
  exit 1
fi

DUMP_FILE="$1"
PGHOST="${PGHOST:-postgres}"
PGPORT="${PGPORT:-5432}"
PGUSER="${PGUSER:-postgres}"
TARGET_DB="${2:-${PGDATABASE:-timetable_db}}"
SUM_FILE="${DUMP_FILE}.sha256"

if [ ! -f "${DUMP_FILE}" ]; then
  echo "[restore] ERROR: Dump file not found: ${DUMP_FILE}" >&2
  exit 1
fi

if [ -f "${SUM_FILE}" ]; then
  echo "[restore] Verifying SHA-256 checksum..."
  sha256sum -c "${SUM_FILE}"
fi

echo "[restore] Ensuring target database '${TARGET_DB}' exists..."
psql -h "${PGHOST}" -p "${PGPORT}" -U "${PGUSER}" -d postgres -tc \
  "SELECT 1 FROM pg_database WHERE datname = '${TARGET_DB}'" | grep -q 1 || \
  psql -h "${PGHOST}" -p "${PGPORT}" -U "${PGUSER}" -d postgres -c "CREATE DATABASE \"${TARGET_DB}\";"

echo "[restore] Restoring dump into '${TARGET_DB}'..."
pg_restore -h "${PGHOST}" -p "${PGPORT}" -U "${PGUSER}" -d "${TARGET_DB}" \
  --clean --if-exists --no-owner --no-privileges "${DUMP_FILE}"

echo "[restore] Verifying restored tables and row counts..."
psql -h "${PGHOST}" -p "${PGPORT}" -U "${PGUSER}" -d "${TARGET_DB}" -c \
  "SELECT 'school' AS tbl, COUNT(*) AS rows FROM school
   UNION ALL SELECT 'app_user', COUNT(*) FROM app_user
   UNION ALL SELECT 'timetable_version', COUNT(*) FROM timetable_version;"

echo "[restore] Completed successfully for '${TARGET_DB}'."
