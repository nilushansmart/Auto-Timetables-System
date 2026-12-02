# Smart Timetables - Frontend Web Application (Sri Lanka School Edition)

Modern React + Vite frontend for the **Multi-School Automatic Timetable System**, designed for Sri Lankan government and private schools.

---

## 🚀 Features

- **Multi-Role Authentication**: JWT-based login supporting `SCHOOL_ADMIN`, `COORDINATOR`, and `TEACHER` roles with automatic session recovery and 401 handling.
- **Interactive Timetable Viewer**:
  - **Class View**: Inspect weekly schedules for any class group (e.g. 6-A, 11-B, 12 Science).
  - **Teacher View**: Dedicated teacher schedule with a **Mobile Day-Card View** optimized for smartphones and weekly desktop matrix.
  - **Room Utilization View**: Track facility occupancy (Science Labs, Computer Labs, Classrooms).
- **Drag-and-Drop with Instant Conflict Rollback**:
  - Drag lessons across periods.
  - On **HTTP 409 Conflict**, the system immediately rolls back the lesson to its original slot and displays the exact clash reason returned by the backend engine (teacher double-booking, class overlap, room collision, or availability constraints).
  - Also includes a keyboard and touch-accessible **Move Lesson** modal dialog.
- **Master Data Management (Full CRUD with Search & Pagination)**:
  - **Teachers**: Workload constraints (max periods per day/week), subject specializations, and interactive slot availability grid (`UNAVAILABLE` / `PREFERRED`).
  - **Classes**: Grade levels (Primary, Junior Secondary, O/L, A/L), mediums (Sinhala, Tamil, English), streams, and class teacher assignments.
  - **Subjects**: Trilingual labels (English, Sinhala, Tamil) and practical/lab flags.
  - **Rooms & Labs**: Facility types and seating capacities.
  - **Time Grid Setup**: School days, period times, interval breaks, and assembly slots.
  - **Lessons & Grouping**: Periods per week, block sizes (single vs double periods), and parallel lesson groups (religion splits and O/L baskets).
- **Automatic Solver & Version Lifecycle**:
  - **Pre-Solve Feasibility Check & Async Solving**: Queue background Timefold solver jobs via Redis, stream live best-score updates over SSE, inspect unmet hard-constraint diagnostics, cancel active jobs, compare two timetable versions, publish, archive, and roll back.
  - **Pinning & Re-solve**: Lock specific lessons with a pin icon, highlight valid/clashing drag-and-drop slots in real time, undo/redo edits, and re-solve around pinned lessons.
- **Trilingual Output & Sharing (`EN` / `සිංහල` / `தமிழ்`)**:
  - Instant UI language switching persisted per user with bundled Noto Sans Sinhala & Noto Sans Tamil fonts.
  - Print-friendly view, downloadable PDF and Excel exports (class, teacher, room, bulk, landscape master), atomic row-validated Excel master data import/export, and revocable mobile-friendly read-only public share links (`/share/:token`).

---

## 🛠️ Tech Stack

- **Framework**: React 19 (`^19.3.1`)
- **Build Tool**: Vite (`^8.3.8`)
- **Styling**: Tailwind CSS v4 (`^4.3.5`) via `@tailwindcss/vite`
- **Routing**: React Router DOM v7 (`^7.18.6`)
- **i18n & Fonts**: `i18next`, `react-i18next`, `@fontsource/noto-sans-sinhala`, `@fontsource/noto-sans-tamil`
- **HTTP Client**: Axios (`^1.21.1`)
- **Animations**: Motion (`^14.14.0`)
- **Icons**: Lucide React (`^1.77.0`)

---

## 📋 Prerequisites & Setup

### 1. Database, Redis, Backend API & Solver Worker
Start PostgreSQL 16 + Redis 7, the Spring Boot API (`http://localhost:8080`), and a separate Solver Worker (`worker` profile):
```powershell
# In repository root
docker compose up -d

# Terminal 1 - Backend API
cd timetables-be
java -jar target\timetables-be-0.0.1-SNAPSHOT.jar

# Terminal 2 - Separate Solver Worker
cd timetables-be
java -jar target\timetables-be-0.0.1-SNAPSHOT.jar --spring.profiles.active=worker
```
*(See the root [README.md](../README.md) for full Phase 2 environment configuration, test commands, known issues, and Phase 3 roadmap.)*

### 2. Frontend Configuration
Create or verify `.env` in `smart_timetables/`:
```env
VITE_API_BASE_URL=http://localhost:8080/api/v1
```

### 3. Install & Start Development Server
```bash
npm install
npm run dev
```
The app will run at **`http://localhost:5173/`**.

---

## 🔑 Demo Credentials

| Role | Email | Password | Access Level |
| :--- | :--- | :--- | :--- |
| **School Admin** | `admin@demoschool.lk` | `admin123` | Full administrative & timetable editing access |

*(You can also click the **"Use Demo Admin Account"** shortcut button on the login screen).*

---

## 📁 Project Architecture

```
smart_timetables/src/
├── api/                  # Axios instance with JWT & 401 interceptor
├── context/              # AuthContext & ToastContext
├── hooks/                # useAuth, useToast, usePagination, useDebounce
├── services/             # Domain API clients (auth, academic, timetable, master, teachers, lessons)
├── routes/               # AppRoutes & role-based ProtectedRoute
├── components/
│   ├── common/           # Button, Input, Select, Modal, Table, Pagination, Badge, Spinner
│   ├── layout/           # AppLayout, Navbar, Sidebar, PageHeader
│   ├── feedback/         # ErrorAlert, ToastContainer
│   └── timetable/        # TimetableGrid, TimetableSlotCell, LessonCard, ClashAlertModal, MoveEntryModal
└── pages/
    ├── auth/             # LoginPage
    ├── dashboard/        # DashboardPage
    ├── time-grid/        # TimeGridPage
    ├── teachers/         # TeacherListPage, TeacherFormModal, TeacherAvailabilityModal
    ├── classes/          # ClassListPage, ClassFormModal
    ├── subjects/         # SubjectListPage, SubjectFormModal
    ├── rooms/            # RoomListPage, RoomFormModal
    ├── lessons/          # LessonListPage, LessonFormModal, LessonGroupModal
    └── timetable/        # TimetablePage, ClassTimetableView, TeacherTimetableView, RoomTimetableView
```
