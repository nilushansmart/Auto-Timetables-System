# Coordinator & Teacher User Guide Outline

## 1. School Coordinator (`COORDINATOR`)
1. **Master Data & Import**
   - Review imported Teachers, Classes, Subjects (English/Sinhala/Tamil), Rooms, and Time Grid.
   - Use **Lessons & Groups** to bind teachers, classes, subject/medium, periods/week, double periods, lab room types, and parallel sync groups (Religion splits, O/L baskets, A/L electives).
2. **Timetable Generation & Editing**
   - Open **Generate Timetable** (`/generate`), resolve any **Pre-Solve Validation** blockers, and launch a solve job (watch live score improvements via SSE).
   - Inspect any soft/unmet constraint report, drag-and-drop entries in **Timetable Viewer** (`/timetable`) with live `<300 ms` clash highlighting, **Pin** locked lessons, **Re-solve Around Pinned**, and **Publish** the final version.
   - Generate printable trilingual PDFs, Excel exports, or revocable read-only public share links (`/share/:token`).
3. **Daily Substitutions & Reporting**
   - Open **Substitutions** (`/substitutions`), pick the date, and mark one or more teachers absent (full day or specific periods).
   - Click **Find Substitute** on each uncovered lesson card to view ranked candidates (free, qualified, balanced weekly load) and assign cover in one click, or mark **No Cover (Free Period)** / **Merge Classes**.
   - Print the **Daily Overview** (`/substitutions/overview`) for the staff room notice board and monitor monthly load & fairness on **Sub Reports** (`/substitutions/reports`).

## 2. Teacher (`TEACHER`)
1. **Mobile-First Daily & Weekly Schedule (`/me/today`)**
   - Signing in as `TEACHER` opens **My Schedule** automatically.
   - View today's regular lessons alongside highlighted **Cover Duties** (showing the original teacher, class, subject, room, and coordinator notes).
   - Swipe left/right (or use day arrows) to step across dates, or switch to the **Week** tab to inspect the full week.
2. **Notifications**
   - Check the top-bar **Bell icon** for newly assigned cover duties or updated/cancelled absences and mark alerts read.
3. **Read-Only Timetable Viewer & Language**
   - Switch UI language anytime between **English**, **සිංහල**, and **தமிழ்** in the header bar; open **Timetable Viewer** (including **Day View** with date overlay) to check class/room schedules and covers.
