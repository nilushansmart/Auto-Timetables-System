# Smart Timetable Management System (Phase 2)

A multi-school Timetable Management and Automatic Scheduling Platform tailored for Sri Lankan school curricula (Grades 1–13, Sinhala/Tamil/English mediums, religion splits, O/L baskets, A/L combined classes, science/ICT labs, and double periods). Built with strict multi-tenant PostgreSQL Row-Level Security (RLS), Timefold Solver, Redis job queuing, Server-Sent Events (SSE), trilingual UI/exports (`en` / `si` / `ta`), and revocable public share links.

---

## 🏗️ Architecture & Project Structure

```text
.
├── docker-compose.yml               # PostgreSQL 16 + Redis 7 containers with healthchecks
├── timetables-be/                   # Backend: Spring Boot 3.3.5, Java 17, Timefold Solver 1.35, OpenPDF, Apache POI
│   ├── src/main/java/me/nilushan/timetables_be/
│   │   ├── config/                  # Security, CORS, OpenAPI, Multi-tenant JPA Tx Manager
│   │   ├── controller/              # REST Controllers (/api/v1/*, /api/public/timetables/*)
│   │   ├── export/                  # PDF (OpenPDF + Noto Sinhala/Tamil shaping), Excel export/template/atomic import
│   │   ├── solver/                  # Modular package (domain, constraints, queue, worker profile, pre-solve check)
│   │   └── service/                 # Business logic, version lifecycle, batch clash detection, share tokens
│   └── src/main/resources/
│       ├── fonts/                   # Embedded Noto Sans, Noto Sans Sinhala & Noto Sans Tamil TTF fonts
│       ├── db/migration/            # Flyway migrations (V1__init.sql .. V5__timetable_share.sql)
│       ├── application.yml          # Shared API configuration + solver/Redis defaults
│       └── application-worker.yml   # Headless worker profile (`web-application-type: none`, Flyway off)
└── smart_timetables/                # Frontend: React 19, Vite, Tailwind CSS v4, Motion UI, i18next
    └── src/
        ├── i18n/                    # English (`en`), Sinhala (`si`), Tamil (`ta`) translations & font helpers
        ├── pages/                   # Login, Dashboard, Generate, Versions, Timetable, Share, Master Data
        └── components/              # Interactive grid, SSE progress, export/share/Excel modals
```

---

## 📋 Prerequisites

- **Java JDK**: Version 17 or higher (`java -version`)
- **Node.js**: Version 18 or higher & npm (`node -v`, `npm -v`)
- **Docker & Docker Compose**: Installed and running (`docker compose version`)
- **PowerShell**: Optional, for Windows verification scripts

---

## 🚀 Running Phase 2 Locally (API + Separate Worker + Redis)

Phase 2 decouples HTTP API requests (`default` profile) from CPU-intensive timetable solving (`worker` profile) via a **Redis** queue (`solver:jobs:queue`) and cancellation/progress Pub/Sub channels.

### 1. Start PostgreSQL 16 & Redis 7
From the repository root:
```bash
docker compose up -d
docker compose ps
```
- **PostgreSQL** (`timetables-postgres`): `localhost:5432`, DB `timetable_db`, user/password `postgres`
- **Redis** (`timetables-redis`): `localhost:6379`

### 2. Package the Backend (Optional when running JAR)
```powershell
cd timetables-be
.\mvnw.cmd clean package
```

### 3. Start the Backend API Server (`default` profile)
In terminal 1 (`http://localhost:8080`, Swagger UI at `/swagger-ui.html`):
```powershell
cd timetables-be
java -jar target\timetables-be-0.0.1-SNAPSHOT.jar
# Or during active development:
# .\mvnw.cmd spring-boot:run
```
- Runs Flyway migrations (`V1`–`V5`) automatically.
- Handles auth, CRUD, pre-solve checks (`/api/solver/check`), job submission (`POST /api/solver/jobs`), SSE streams (`GET /api/solver/jobs/{id}/events`), drag-and-drop clash checks, PDF/Excel export, Excel import, and public share resolution (`/api/public/timetables/{token}`).

### 4. Start the Separate Solver Worker (`worker` profile)
In terminal 2 (can be scaled horizontally by starting additional worker instances):
```powershell
cd timetables-be
java -jar target\timetables-be-0.0.1-SNAPSHOT.jar --spring.profiles.active=worker
# Or via Maven:
# .\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--spring.profiles.active=worker"
```
- `application-worker.yml` disables the HTTP web server (`spring.main.web-application-type: none`) and Flyway.
- Consumes queued jobs from Redis (`solver:jobs:queue`), publishes live best-score updates over Redis Pub/Sub -> API SSE, saves the resulting `DRAFT` `timetable_version` + unmet-constraints JSON report (if any hard constraints remain broken), and recovers orphaned `RUNNING` jobs on startup once their 10s Redis heartbeat TTL expires.

### 5. Start the Frontend (Vite + React)
In terminal 3 (`http://localhost:5173`):
```bash
cd smart_timetables
npm install
npm run dev
```
Ensure `smart_timetables/.env` contains:
```env
VITE_API_BASE_URL=http://localhost:8080/api/v1
```

---

## 🔐 Key Environment Variables (`timetables-be`)

| Variable | Default | Purpose |
| :--- | :--- | :--- |
| `DB_URL` | `jdbc:postgresql://localhost:5432/timetable_db` | PostgreSQL JDBC URL |
| `DB_USERNAME` / `DB_PASSWORD` | `postgres` / `postgres` | Database credentials |
| `REDIS_HOST` / `REDIS_PORT` | `localhost` / `6379` | Redis host/port for job queue & SSE events |
| `JWT_SECRET` | dev fallback key | Override with 256-bit secret in production |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Allowed frontend origins |
| `SOLVER_TIME_LIMIT_SECONDS` | `30` (max `300`) | Default & max solver time limits |

---

## 📊 Phase 2 Features & Capabilities

- **Asynchronous Timefold Solver (`solver`)**:
  - **Hard constraints**: Teacher conflict, Class conflict (with parallel `lesson_group` sharing), Teacher unavailable slot, Teacher max periods/day, Parallel group sync (religion splits, O/L baskets, A/L electives), Double periods (consecutive teaching slots, same room, never spanning interval), Room conflict, Required room type, Room capacity, Pinned entry locking.
  - **Soft constraints** (weights configurable in `constraint_config`): Subject max per day, Heavy subject last period, Teacher gap minimization, Teacher load balance across days, Teacher preferred slots, Class teacher in Period 1, Avoid same subject twice/day (unless double period).
  - **Pre-solve feasibility validator & unmet-constraint reports**: Blocks mathematically impossible workloads before queuing (`HTTP 400`), or stores per-constraint & per-lesson violation diagnostics on infeasible solves.
- **Interactive Editing & Versioning**:
  - Pin/unpin lessons, drag-and-drop moves with sub-300ms batch clash highlighting (`POST /entries/check-clash`) and `409 Conflict` rollback, Undo/Redo stack, side-by-side version comparison, Publish / Archive / Rollback lifecycle (`1 PUBLISHED` version per school per term).
- **Trilingual UI, Exports & Public Sharing**:
  - `i18next` UI switcher (`English`, `සිංහල`, `தமிழ்`) persisted per user with locally bundled `@fontsource/noto-sans-sinhala` & `@fontsource/noto-sans-tamil`.
  - PDF exports via OpenPDF with Indic ligature/conjunct shaping (`GET /api/export/timetables/{versionId}/classes|teachers|rooms/{id}.pdf`, bulk `.pdf`, landscape `master.pdf?lang=si|ta|en`).
  - Excel exports + downloadable multi-sheet template + atomic row-validated master data import (`POST /api/v1/excel/import`, including optional `lesson_group` / `group_type` columns).
  - Revocable token-based mobile read-only share links (`/share/:token`, backed by PostgreSQL `SECURITY DEFINER` function `resolve_active_timetable_share`).
- **Performance vs NFR-1.3** (`<= 2 min` to first feasible solution):
  - 30 teachers / 20 classes (384 periods): **11.2s** first feasible (`0 hard`), `-2068 soft` in ~31s.
  - 60 teachers / 40 classes (768 periods): **56.3s** first feasible (`0 hard`), `-3927 soft` in ~124s.

---

## 🧪 Running Tests & Builds

```powershell
# Backend unit & integration test suite
cd timetables-be
.\mvnw.cmd test

# Frontend lint & production bundle
cd ..\smart_timetables
.\node_modules\.bin\eslint.cmd src
npm run build
```

---

## ⚠️ Known Issues & Limitations

1. **Worker crash recovery heartbeat delay**: Orphaned `RUNNING` jobs hold a 10-second Redis heartbeat TTL (`heartbeat-ttl-seconds: 10`). If a worker restarts in under 10 seconds after an ungraceful `SIGKILL`, `recoverStaleRunningJobs()` waits until the TTL expires (avoiding false recovery against peer workers).
2. **Pre-existing baseline ESLint warnings in legacy Phase 1 JSX files**: Unused `React` default imports (`no-unused-vars`) remain in older Phase 1 components/pages; all Phase 2 i18n, export, share, and generation modules pass ESLint with 0 errors.
3. **Direct browser DevTools UI automation in CI**: In environments without Chrome remote debugging enabled (`chrome://inspect/#remote-debugging`), frontend UI flows are validated through ESLint, Vite production build, and live end-to-end API checks.
4. **Student-level elective clashes**: Out of MVP scope; scheduling enforces group/basket synchronization at class/group granularity rather than individual student course selections.

---

## 🔮 Phase 3 Next Steps

1. **Daily Cover & Substitution Management**: Track `teacher_absence` and recommend/assign qualified free substitute teachers (`substitution` workflow).
2. **Audit Log Viewer & Activity Trail**: Surface `audit_log` records for logins, imports, generations, publishes, and manual edits (`FR-11.1`).
3. **Production Deployment & CI/CD**: Containerize API & Worker images cleanly (multi-stage Dockerfiles in `docker-compose.yml`), HTTPS termination, secrets management, and automated PostgreSQL backups.
4. **Notification & Zonal Reporting**: Optional email/SMS notifications on publish/substitution and read-only zonal/provincial aggregate reporting (`FR-10.4`).
