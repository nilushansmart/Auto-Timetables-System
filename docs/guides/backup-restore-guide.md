# Backup & Restore Guide (`NFR-5.2`)

## 1. Automated Daily Backups (30-Day Retention)
`docker-compose.prod.yml` runs the `postgres-backup` service on a daily `02:00 Asia/Colombo` cron schedule using `infra/scripts/backup-postgres.sh`.

Each run performs:
1. Custom-format compressed `pg_dump -Fc` to `/backups/<db>_<YYYYMMDD_HHMMSS>.dump`.
2. Empty-file safety check (`[ ! -s ... ]` exits non-zero).
3. SHA-256 checksum generation (`.dump.sha256`).
4. Retention pruning removing `.dump` and `.sha256` files older than `BACKUP_RETENTION_DAYS` (default `30`).

### Running an On-Demand Backup
```bash
docker compose -f docker-compose.prod.yml exec postgres-backup /usr/local/bin/backup-postgres.sh
```

## 2. Restore Procedure (`infra/scripts/restore-postgres.sh`)
Before restoring over production, test into a staging/verification database first:

```bash
# 1. List available dumps and checksums
docker compose -f docker-compose.prod.yml exec postgres-backup ls -lh /backups

# 2. Restore into a verification database first to validate integrity
docker compose -f docker-compose.prod.yml exec -T postgres-backup sh /dev/stdin \
  < infra/scripts/restore-postgres.sh /backups/<dump-filename>.dump timetable_restore_verify

# Or copy/mount restore-postgres.sh into the container:
docker cp infra/scripts/restore-postgres.sh <backup-container-id>:/tmp/restore-postgres.sh
docker exec <backup-container-id> sh /tmp/restore-postgres.sh /backups/<dump-filename>.dump timetable_restore_verify
```

The restore script:
1. Verifies the `.sha256` checksum automatically if present.
2. Ensures the target database exists.
3. Restores schema, constraints, RLS policies, functions, and data with `pg_restore --clean --if-exists --no-owner --no-privileges`.
4. Prints verification row counts (`school`, `app_user`, `timetable_version`).

### Production Cutover Restore
1. Stop write traffic (`docker compose -f docker-compose.prod.yml stop api worker`).
2. Execute `restore-postgres.sh /backups/<dump>.dump timetable_db`.
3. Restart `api` and `worker` and verify `/actuator/health/readiness`.
