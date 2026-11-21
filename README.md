# Smart Timetable Management System (Full Stack MVP)

A comprehensive, multi-school Timetable Management and Scheduling Platform tailored for national and provincial school curricula. Built with high performance, strict multi-tenant row-level security (RLS), and interactive drag-and-drop scheduling.

---

## 🏗️ Architecture & Project Structure

```text
.
├── docker-compose.yml           # PostgreSQL 16 Alpine container with healthchecks
├── full_stack_verification.ps1  # Automated end-to-end verification suite
├── docs/                        # Architecture documentation, schema, and ER diagrams
│   ├── requirements.txt         # Functional and non-functional requirements
│   ├── schema.sql               # PostgreSQL DDL with RLS policies (source of truth)
│   └── er-diagram.mermaid       # Database ER diagram
├── timetables-be/               # Backend: Spring Boot 3.4.5, Java 17+, JPA, RLS, JWT
│   ├── src/main/java/me/nilushan/timetables_be/
│   │   ├── config/              # Security, CORS, OpenAPI, Multi-tenant Tx Manager
│   │   ├── controller/          # REST Controllers with dynamic service dispatch (/api/v1/*)
│   │   ├── dto/                 # Request & Response DTOs
│   │   ├── exception/           # Custom business exceptions & GlobalExceptionHandler
│   │   ├── mapper/              # Entity <-> DTO mappers
│   │   ├── model/entity/        # JPA Entities mirroring PostgreSQL schema
│   │   ├── repository/          # Spring Data JPA Repositories
│   │   ├── security/            # JWT authentication filter & token provider
│   │   └── service/             # Service interfaces & service/impl implementations
│   └── src/main/resources/
│       ├── db/migration/        # Flyway migrations (V1__init.sql, V2__demo_seed.sql)
│       └── application.yml      # Environment-variable-driven configuration
└── smart_timetables/            # Frontend: React 18, Vite 6, Tailwind CSS, Motion UI
    ├── src/
    │   ├── api/                 # Axios client with JWT interceptor & 401 handling
    │   ├── components/
    │   │   ├── common/          # Button, Modal, Card, Input, Select, Badge, Table, Pagination
    │   │   ├── layout/          # Navbar, Sidebar, PageContainer, ProtectedRoute
    │   │   ├── feedback/        # Toast, Spinner, EmptyState, ConfirmDialog
    │   │   └── timetable/       # TimetableGrid, SlotCell, EntryCard, ConflictModal
    │   ├── context/             # AuthContext, ToastContext
    │   ├── hooks/               # useAuth, useToast, usePagination, useDebounce
    │   ├── pages/               # Login, Dashboard, TimeGrid, Teachers, Classes, Subjects, Rooms, Lessons, Timetable
    │   ├── routes/              # AppRoutes with role-based guard (SCHOOL_ADMIN, COORDINATOR, TEACHER)
    │   └── services/            # Domain API services mirroring backend endpoints
    └── package.json
```

---

## 📋 Prerequisites

- **Java JDK**: Version 17 or higher (`java -version`)
- **Node.js**: Version 18 or higher & npm (`node -v`, `npm -v`)
- **Docker & Docker Compose**: Installed and running daemon (`docker compose version`)
- **PowerShell**: For running automated verification on Windows

---

## 🚀 Quick Start & Setup

### 1. Start the Database (PostgreSQL 16)
From the root directory:
```bash
docker compose up -d
```
Verify the container is healthy:
```bash
docker compose ps
```
The database listens on `localhost:5432` with database `timetable_db`, user `postgres`, password `postgres`.

### 2. Start the Backend (Spring Boot)
In a new terminal:
```bash
cd timetables-be
# On Windows:
.\mvnw.cmd spring-boot:run
# On Linux/macOS:
./mvnw spring-boot:run
```
- Flyway automatically applies `V1__init.sql` and `V2__demo_seed.sql`.
- The backend starts on `http://localhost:8080`.
- Swagger / OpenAPI documentation is accessible at `http://localhost:8080/swagger-ui.html` and `http://localhost:8080/v3/api-docs`.

### 3. Start the Frontend (Vite + React)
In another terminal:
```bash
cd smart_timetables
npm install
npm run dev
```
- The frontend will be available at `http://localhost:5173`.
- Proxy / base URL defaults to `http://localhost:8080` (configured in `.env`).

---

## 🔐 Default Credentials

| Role | Email | Password | Permissions |
| :--- | :--- | :--- | :--- |
| **School Administrator** | `admin@demoschool.lk` | `admin123` | Full CRUD across all master data, time slots, lessons, and timetable entries |
| **Teacher** | `teacher@demoschool.lk` | `admin123` | Read-only view for teacher/class schedules; mutation actions are forbidden (403) |
| **Second School Admin** | `admin@royal.lk` | `admin123` | Multi-tenant isolated school admin (School ID 2) |

---

## 🧪 Verification & Automated Testing

### Run End-to-End Test Suite
To verify the complete full-stack integration (service health, master data setup, timetable placement, drag-and-drop movement, 409 conflict detection, edit/delete persistence, teacher role enforcement, and PostgreSQL RLS tenant isolation):
```powershell
powershell -ExecutionPolicy Bypass -File full_stack_verification.ps1
```

### Run Backend Unit Tests
```bash
cd timetables-be
.\mvnw.cmd test
```
*Executes unit tests for `ClashDetectionServiceTest` (validating teacher, class, and room double-booking collision rules and elective group sharing).*

### Run Frontend Production Build
```bash
cd smart_timetables
npm run build
```
*Validates TypeScript/ESLint/Vite bundling with 0 compilation errors.*

---

## 🛡️ Multi-Tenancy & Row-Level Security (RLS)

- Every authenticated request derives the tenant (`school_id`) exclusively from the verified JWT claim.
- The `TenantAwareJpaTransactionManager` sets `SET LOCAL app.school_id = '<id>'` on every PostgreSQL connection transaction.
- PostgreSQL Row-Level Security (`FORCE ROW LEVEL SECURITY`) enforces database-level isolation. Any attempt by School 1 to read School 2 records returns an empty set / `404 Not Found`.

---

## 🔮 Phase 2 Roadmap & Extension Points

The codebase was architected with clean extension points for Phase 2:
1. **Timefold AI Solver**:
   - `SolverService` interface extension point to optimize constraint satisfaction problems (hard & soft constraints) into `timetable_entry` proposals.
2. **Redis Task Queue**:
   - Asynchronous job execution for background timetable generation and long-running schedules via Redis streams or Celery-style workers.
3. **Export Engine**:
   - PDF export (via OpenPDF / iText) and Excel export (via Apache POI) for printable master grids, teacher timetables, and classroom posters.
4. **Teacher Substitution Workflow**:
   - Daily leave tracking, automated substitution suggestions based on teacher availability, workload balancing, and subject capability matching.
