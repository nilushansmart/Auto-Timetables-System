# Production Deployment Guide

## 1. Architecture Overview
Production deploys 7 containers behind a single HTTPS entry point via `docker-compose.prod.yml`:
1. **`reverse-proxy` (`caddy:2.8-alpine`)**: Terminates TLS (`:443`), redirects HTTP (`:80`) → HTTPS, injects HSTS/security headers, serves frontend SPA, and proxies `/api/*` with streaming flush (`flush_interval -1`) for SSE solver updates.
2. **`frontend` (`nginx:1.27-alpine`)**: Serves the compiled React/Vite bundle with gzip and immutable `/assets/` caching.
3. **`api` (`timetables-be` `prod` profile)**: Serves REST APIs, runs Flyway migrations (`V1`–`V10`), exposes `/actuator/health/readiness` and `/actuator/prometheus`.
4. **`worker` (`timetables-be` `prod,worker` profiles, default `2` replicas)**: Headless Timefold Solver workers (`spring.main.web-application-type=none`) sharing the Redis queue (`BLPOP` + `SET NX` job claim lock).
5. **`postgres` (`postgres:16-alpine`)**: Primary database with PostgreSQL Row-Level Security (`FORCE ROW LEVEL SECURITY`) and non-superuser role provisioning (`infra/postgres/01-init-app-role.sh`).
6. **`redis` (`redis:7-alpine`)**: Password-protected Redis (`AOF` persistence) for solver queue, SSE Pub/Sub, worker heartbeats, and login rate limiting.
7. **`postgres-backup` (`postgres:16-alpine` cron)**: Runs `infra/scripts/backup-postgres.sh` daily at `02:00 Asia/Colombo` with 30-day retention.

## 2. Required Environment Variables
Copy `.env.example` to `.env` (gitignored) and replace every secret before starting:
- `POSTGRES_PASSWORD`, `APP_DB_PASSWORD`, `REDIS_PASSWORD`
- `JWT_SECRET` (minimum 32-character / 256-bit random string)
- `SITE_ADDRESS` (e.g., `timetables.example.lk`, or `localhost` for local internal TLS)
- `CORS_ALLOWED_ORIGINS` (e.g., `https://timetables.example.lk`)
- `OPENAPI_ENABLED=false` (recommended in production)

## 3. Starting & Scaling in Production
```bash
# Build images and start all services (2 solver workers by default)
docker compose -f docker-compose.prod.yml up -d --build

# Check health & readiness
docker compose -f docker-compose.prod.yml ps

# Scale solver workers horizontally during term-start peaks
docker compose -f docker-compose.prod.yml up -d --scale worker=4 --no-recreate
```

## 4. Observability & Security Checklist
- **Health Probes**: `/actuator/health/liveness` and `/actuator/health/readiness` (checks PostgreSQL + `RedisSolverHealthIndicator`).
- **Metrics**: Scrape `/actuator/prometheus` internally (`solver_jobs_*`, `auth_login_*`, `app_errors_captured`, JVM & Hikari pool metrics).
- **Structured Logs**: Production logs emit single-line JSON with `requestId` (`X-Request-Id`), `schoolId`, `userId`, and `role`.
- **Error Webhook**: Set `ERROR_TRACKER_WEBHOOK_URL` to forward backend uncaught exceptions (`GlobalExceptionHandler`, worker crashes) and `VITE_ERROR_TRACKING_URL` at frontend build time for `ErrorBoundary` telemetry.
