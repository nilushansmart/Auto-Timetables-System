# Smart Timetable Management System

A multi-school Timetable Management, Automatic Scheduling, Substitution, and Regional Reporting Platform tailored for Sri Lankan school curricula (Grades 1–13, Sinhala/Tamil/English mediums, religion splits, O/L baskets, A/L combined classes, science/ICT labs, and double periods). Built with PostgreSQL Row-Level Security (RLS), Timefold Solver, Redis queuing + SSE, trilingual UI/exports (`en` / `si` / `ta`), and production container/CI/observability tooling.

---

## Architecture & Project Structure

```text
.
├── .github/workflows/ci.yml              # CI: Backend tests, npm audit, ESLint, Vite build, Docker builds
├── docker-compose.yml                    # Local dev PostgreSQL 16 + Redis 7
├── docker-compose.prod.yml               # Production stack: Postgres, Redis, API, 2x Workers, Frontend, Caddy HTTPS, Backup
├── .env.example                          # Production environment configuration template (zero secrets in repo)
├── infra/
│   ├── caddy/Caddyfile                   # HTTPS reverse proxy + HSTS/security headers + SSE streaming proxy
│   ├── postgres/01-init-app-role.sh      # Least-privilege non-superuser role (`timetables_app`, `NOBYPASSRLS`)
│   └── scripts/
│       ├── backup-postgres.sh            # Daily compressed `pg_dump -Fc` + SHA-256 + 30-day retention
│       ├── restore-postgres.sh           # Checksum-verified `pg_restore` + row-count verification
│       └── verify_production_e2e.ps1     # 3-user E2E + NFR latency verification script
├── docs/guides/                          # Admin, Deployment, Backup/Restore, and Coordinator/Teacher guides
├── timetables-be/                        # Spring Boot 3.3.5, Java 17, Timefold Solver 1.35, Actuator/Prometheus
│   ├── Dockerfile                        # Multi-stage non-root JAR image for API (`prod`) and Worker (`prod,worker`)
│   └── src/main/resources/db/migration/  # Flyway V1__init.sql .. V10__production_hardening.sql
└── smart_timetables/                     # React 19, Vite, Tailwind CSS v4, Motion UI, i18next
    ├── Dockerfile                        # Multi-stage Node 20 -> Nginx 1.27 SPA container
    └── nginx.conf                        # Gzip, immutable hashed assets, security headers
```

---

## Documentation Guides

- [Administrator Guide](docs/guides/admin-guide.md) (`PLATFORM_ADMIN` & `SCHOOL_ADMIN`)
- [Production Deployment Guide](docs/guides/deployment-guide.md) (Docker Compose, Caddy TLS, Worker Scaling, Metrics)
- [Backup & Restore Guide](docs/guides/backup-restore-guide.md) (30-Day Retention & Tested Restore)
- [Coordinator & Teacher User Guide Outline](docs/guides/user-guide-outline.md)

---

## Quick Start (Local Development)

### 1. Start PostgreSQL 16 & Redis 7
```bash
docker compose up -d
```

### 2. Start Backend API & Solver Worker
```powershell
cd timetables-be
.\mvnw.cmd test
java -jar target\timetables-be-0.0.1-SNAPSHOT.jar
# In a second terminal (scale horizontally by launching extra worker instances):
java -jar target\timetables-be-0.0.1-SNAPSHOT.jar --spring.profiles.active=worker
```

### 3. Start Frontend
```bash
cd smart_timetables
npm install
npm run dev
```

---

## Production Stack (`docker-compose.prod.yml`)

```bash
cp .env.example .env
# Edit .env and set strong passwords & 32+ char JWT_SECRET
docker compose -f docker-compose.prod.yml up -d --build
```
- **API Probes**: `/actuator/health/liveness`, `/actuator/health/readiness`, `/actuator/prometheus`
- **Access & Refresh Tokens**: Short-lived access JWT (`15m` in `prod`) with rotated SHA-256 hashed refresh tokens (`/api/v1/auth/refresh`, `/api/v1/auth/logout`), login rate-limiting + lockout (`HTTP 429`), `@StrongPassword` enforcement, and hardened HTTP security headers.

---

## Key Environment Variables

| Variable | Dev Default | Production Requirement | Purpose |
| :--- | :--- | :--- | :--- |
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | Localhost Postgres | Required in `.env` | PostgreSQL JDBC connection |
| `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` | `localhost` / `6379` | Required in `.env` | Solver queue, SSE Pub/Sub, login limiter |
| `JWT_SECRET` | Dev fallback | Required (`32+` chars) | HMAC-SHA signing secret (`application-prod.yml` has no fallback) |
| `JWT_EXPIRATION_MS` / `JWT_REFRESH_EXPIRATION_MS` | `24h` / `7d` | `900000` (15m) / `604800000` (7d) | Access & refresh token lifetimes |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Explicit HTTPS origin(s) | Strict CORS origin whitelist |
| `OPENAPI_ENABLED` | `true` | `false` | Disables public Swagger UI in production |
| `WORKER_REPLICAS` | `1` | `2+` | Independent horizontal solver workers |
| `BACKUP_RETENTION_DAYS` | `—` | `30` | Automated `pg_dump` retention window |

---

## Measured & Target Performance (`NFR-1.1` – `NFR-1.3`)

| Requirement | Target | Status / Evidence |
| :--- | :--- | :--- |
| **NFR-1.1** Normal pages & API reads | `<= 2 s` | Verified `< 200 ms` locally on `/teachers`, `/platform/schools`, `/zonal/dashboard` in earlier Phase 2/3 suites; `infra/scripts/verify_production_e2e.ps1` benchmarks live prod |
| **NFR-1.2** Drag-and-drop clash check | `<= 300 ms` | Batch endpoint `POST /entries/check-clash` designed for single-round-trip slot validation |
| **NFR-1.3** Typical school (60 teachers / 40 classes) solve | `<= 2 min` feasible | Phase 2 measured `56.3s` first feasible (`0 hard`), `-3927 soft` in `~124s` |

---

## Known Issues & Limitations

1. **Docker Service Stopped in Current Workstation Session**: Live container orchestration (`docker-compose.prod.yml`), tested container backup/restore, multi-container 2-worker scaling, and live browser 3-user E2E/latency runs await starting Docker Desktop (`com.docker.service`).
2. **Pre-existing ESLint Warnings in Legacy Phase 1 JSX Files**: Unused `React` imports exist in untouched Phase 1 pages; all Phase 2 & Phase 3 modules and hardened auth/telemetry modules pass targeted ESLint (`--max-warnings=0`).
3. **Worker Crash Recovery Heartbeat Window**: Ungraceful `SIGKILL` of a worker waits up to `heartbeat-ttl-seconds` (`10s`) before stale `RUNNING` jobs are marked `FAILED` so peer workers are never falsely interrupted.
4. **Student-Level Elective Clashes**: Scheduling enforces parallel sync groups at class/basket granularity rather than individual student course selections.
