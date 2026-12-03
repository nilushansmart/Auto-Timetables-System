# Administrator Guide (`PLATFORM_ADMIN` & `SCHOOL_ADMIN`)

## 1. Platform Administrator (`PLATFORM_ADMIN`)
Platform Administrators manage school tenants, billing, templates, zonal officer access, and PDPA data lifecycle across the multi-school platform without accessing school-level teacher/timetable personal data.

### Onboarding a New School
1. Sign in as `PLATFORM_ADMIN` (lands on **Schools**, `/platform/schools`).
2. Click **Create School** (`/platform/schools/new`) and complete the 5-step onboarding wizard:
   - **Details**: School name, census number, school type (`GOV_1AB`, `GOV_1C`, `GOV_TYPE2`, `GOV_TYPE3`, `PRIVATE`), province, zone, district, and timezone (`Asia/Colombo`).
   - **Template**: Pick one of the 5 Sri Lankan curriculum templates (`GOV_1AB_STANDARD`, `GOV_1C_STANDARD`, `GOV_TYPE2_STANDARD`, `GOV_TYPE3_PRIMARY`, `PRIVATE_STANDARD`). This automatically provisions time slots, grades, streams, mediums, trilingual subjects (`en`/`si`/`ta`), and default solver weights.
   - **Subscription Plan**: Choose an active plan (`FREE`, `STANDARD`, `PRO`, etc.) and trial duration.
   - **First Admin**: Enter the initial `SCHOOL_ADMIN` full name and email.
   - **Summary**: Review and submit. Copy the generated **one-time password setup link** (valid 48 hours; never stored in plaintext).

### Managing Subscriptions & Invoices
- Open a school detail view (`/platform/schools/:schoolId`) or **Plans & Invoices** (`/platform/plans`).
- Generate period invoices and click **Mark Paid** after offline payment verification to extend the active period.
- If a subscription expires, timetable viewing and exports remain available (`GET`), while timetable generation (`POST /api/solver/jobs`) returns `402 Payment Required` (`SUBSCRIPTION_EXPIRED`) until renewed.

### Zonal Officer Scope Management
- Platform Admins create `ZONAL_OFFICER` accounts (`POST /api/v1/platform/zonal-officers`) and assign access either by specific `schoolIds` or by `province`/`zone` scope (`PUT /api/v1/platform/zonal-officers/{id}/assignments`).

### PDPA Compliance & Deletion Lifecycle (`/platform/data-tools`)
- **Export School Archive**: Download all school tables as a ZIP of JSON or CSV files (`GET /api/v1/platform/schools/{id}/data-export?format=json|csv`).
- **Soft Delete & Retention**: Deleting a school immediately revokes user logins and public share links while keeping data for `PDPA_RETENTION_DAYS` (default `30` days).
- **Restore or Permanent Purge**: Restore a soft-deleted school before the deadline, or run `purge` after the retention deadline to execute PostgreSQL `purge_school_data(p_school_id)` irreversibly. All actions are recorded in `audit_log`.

---

## 2. School Administrator (`SCHOOL_ADMIN`)
1. Open the one-time password setup link (`/setup-password?token=...`) and choose a strong password (`8+` chars with uppercase, lowercase, digit, and special character, no spaces).
2. Configure **Academic Years & Terms**, **Time Grid**, **Teachers** (including subject+medium qualifications and max periods), **Classes**, **Subjects**, **Rooms**, and **Lessons & Parallel Groups** (or bulk import via **Excel Template Import**).
3. Delegate scheduling and daily substitution operations to `COORDINATOR` accounts and monitor daily teacher load and timetable versions.
