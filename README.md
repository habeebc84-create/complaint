# CampusVoice — Digital Campus Complaint Tracking and Resolution System

> **Your Campus. Your Voice. Your Solution.**
> Submit, track and resolve campus complaints through one transparent and efficient digital platform.

Spring Boot + Spring Security + MySQL (Flyway) backend with a fast HTML/CSS/vanilla-JS frontend served by Spring Boot.
Three roles: **Student**, **Admin**, **Department**.

## Status (honest)

| Area | State |
|---|---|
| Database schema (10 tables, Flyway V1 + V2 reference departments) | ✅ Done, migrates on MySQL 8.4.11 |
| Auth: session login, BCrypt(12), CSRF, portal/role check, login throttling, forced password change | ✅ Done + tested |
| REST APIs: student / admin / department / public tracker / notifications / reports | ✅ Done + tested |
| Complaint lifecycle (CMP-YYYY-00001 IDs, assign, priority + SLA due date, status rules, notes, evidence, feedback) | ✅ Done + tested |
| In-app notifications | ✅ Done + tested (API) |
| Analytics (live from DB) + PDF / CSV reports | ✅ Done + tested |
| Public website (home, about, how it works, contact, login × 3, register, public tracker) | ✅ Built (HTML/CSS/JS) — browser-checked only via HTTP, not on a real phone |
| Student / Admin / Department portal pages (dashboards, tables, charts) | 🚧 **In progress** — the page shells and shared JS (`js/lib.js`, `js/shell.js`) exist; the per-portal scripts `js/portal-*.js` are being finished in follow-up commits. Until then every feature is usable through the REST API. |
| Demo data profile (`demo`) | 🚧 In progress |
| Deployment (Render) | ⏳ Not deployed — files are ready (`Dockerfile`, `render.yaml`); needs your own accounts |

## Features
- Student registration (name, register number, department, email, phone, password) and sign-in with email **or** register number.
- Complaint submission with category, location, description, up to 5 attachments (JPG/PNG/WebP/PDF/DOCX, 5 MB each, checked by file signature, not just extension).
- Complaint IDs `CMP-2026-00001` (per-year, atomic counter).
- Status flow **Pending → In Progress → Resolved** (resolution notes required; only admins can reopen). Full status history.
- Priorities Low / Medium / High / Critical with SLA targets (7 days / 4 days / 48 h / 24 h) and **overdue** flags.
- Role-scoped access: students see only their own complaints, departments only complaints assigned to them (others return 404).
- **Anonymous option**: the student's identity is hidden from the department (admin still sees it).
- **Duplicate hint**: `/api/student/complaints/similar` lists open complaints in the same category and location.
- Public tracker by complaint ID — shows status/timeline only, never personal data; rate-limited.
- Notifications for every event (submitted, reviewed, assigned, status, resolved, notes, evidence, feedback).
- Feedback (1–5 stars + comment), once per resolved complaint.
- Analytics: by category, status, priority, month, department performance (resolution rate, on-time rate, avg hours, rating).
- Reports: filtered CSV (formula-injection safe) and PDF (OpenPDF).
- Dark navy liquid-glass design, light/dark toggle, responsive, `prefers-reduced-motion` respected.

## Tech stack
| Layer | Choice |
|---|---|
| Backend | Java 21, Spring Boot 4.2, Spring Security 7 (session auth, BCrypt, CSRF cookie + header), Spring Data JPA, JdbcTemplate for queries |
| Database | MySQL 8 (Flyway migrations) |
| Frontend | HTML, CSS, vanilla JS (ES modules), Chart.js 4.6.3 (MIT), Lucide icons 1.89.0 (ISC) — vendored, no CDN |
| Reports | OpenPDF 3.0.7, CSV |
| Animation | CSS transitions/keyframes + IntersectionObserver reveals. (No React, so no Framer Motion.) |

## Run locally
Requirements: JDK 21, Maven 3.9+, MySQL 8.

```bash
mysql -uroot -e "CREATE DATABASE campus_complaints CHARACTER SET utf8mb4; CREATE USER 'campus'@'localhost' IDENTIFIED BY '<choose-a-password>'; GRANT ALL ON campus_complaints.* TO 'campus'@'localhost';"
cp .env.example .env    # fill in DB_* and ADMIN_BOOTSTRAP_*; set COOKIE_SECURE=false for http://localhost
set -a; . ./.env; set +a
mvn spring-boot:run     # or: mvn -DskipTests package && java -jar target/campus-complaints.jar
```
Open http://localhost:8080. The first admin is created from `ADMIN_BOOTSTRAP_EMAIL` / `ADMIN_BOOTSTRAP_PASSWORD` **only when no admin exists**; remove the password variable afterwards. Department logins are created by the admin (they must change the temporary password on first sign-in).

## Tests
```bash
mysql -uroot -e "CREATE DATABASE campus_complaints_test CHARACTER SET utf8mb4; GRANT ALL ON campus_complaints_test.* TO 'campus'@'localhost';"
export TEST_DB_URL=jdbc:mysql://127.0.0.1:3306/campus_complaints_test TEST_DB_USERNAME=campus TEST_DB_PASSWORD=<password>
mvn test
```
- `UnitTests` — complaint-ID format, status rules, file signature validation, CSV injection guard, password policy, login throttle.
- `IntegrationTests` (real MySQL, MockMvc) — generic login errors, portal mismatch, CSRF required, duplicate registration, role cannot be self-assigned, brute-force throttle, RBAC (student ↔ admin/department APIs, student A vs B, unassigned department, anonymous masking), public tracker privacy, attachment rejection, full lifecycle (IDs, assign, priority, status rules, notes, notifications, feedback once, analytics counts, CSV/PDF, attachment access), security headers.

Last run: **15 tests, 0 failures** on MySQL 8.4.11 (Java 21.0.13).

## Deploy (free options, checked 9 Dec 2026 — re-check before signing up)
**App host — Render (Docker web service, Free instance):** no card needed for the free tier per Render's own article; 512 MB RAM / 0.1 CPU, sleeps after 15 min idle (≈1 min cold start), 750 free instance-hours per month.
1. Render → New → Blueprint (uses `render.yaml`) or New → Web Service → this repo → Runtime **Docker**, Instance **Free**.
2. Health check path `/actuator/health`. The app listens on Render's `PORT` automatically.
3. Set the environment variables below.

**Database — TiDB Cloud Starter (MySQL-compatible):** free, no card; 5 GiB row storage + 50M request units per month per instance; TLS required on port 4000; user names have a prefix like `xxxx.root`. It is TiDB, not MySQL itself — this app was tested on MySQL 8.4 only, so watch the first migration.
- `DB_URL=jdbc:mysql://<host>:4000/campus_complaints?sslMode=VERIFY_IDENTITY` (create the `campus_complaints` database first in the TiDB SQL editor).

Aiven's free MySQL: a 1 Dec 2026 comparison reports Aiven stopped creating free MySQL services on 6 Nov 2026, while Aiven's docs pages still describe a free MySQL plan — check the Aiven console before relying on it. If available: `DB_URL=jdbc:mysql://<host>:<port>/defaultdb?sslMode=REQUIRED`.

### Environment variables
| Name | Required | Notes |
|---|---|---|
| `DB_URL` | yes | JDBC URL incl. `sslMode` |
| `DB_USERNAME` / `DB_PASSWORD` | yes | |
| `ADMIN_BOOTSTRAP_EMAIL` / `ADMIN_BOOTSTRAP_PASSWORD` | first start | creates the first admin if none exists (password ≥ 10 chars, letters + digits) |
| `ADMIN_BOOTSTRAP_NAME` | no | default "System Administrator" |
| `COOKIE_SECURE` | no | default `true` (keep true on HTTPS) |
| `APP_CAMPUS_NAME`, `APP_SUPPORT_EMAIL` | no | shown on the site / contact page |
| `APP_TIME_ZONE` | no | default `Asia/Kolkata` |
| `PORT` | set by host | default 8080 |
| `SPRING_PROFILES_ACTIVE=demo` + `DEMO_PASSWORD` | no | optional labelled demo data (in progress) |

## Frontend on Vercel + backend on Render

Vercel only serves the static frontend (`vercel.json` → `src/main/resources/static`, no build). It cannot run the Java/Spring Boot server, so until the backend is deployed every page shows an honest amber banner: *"Backend not connected yet — sign-in, registration and complaint tracking will work once the server is deployed."* The public pages (home, about, how it works, contact) work fully without the backend.

When the Render service is live, connect it **through Vercel rewrites** so the browser keeps talking to one origin (the session cookie and CSRF cookie stay same-origin, and the CSP `connect-src 'self'` keeps working). Add this to `vercel.json`, replacing the host with your Render URL:

```json
"rewrites": [
  { "source": "/api/:path*", "destination": "https://<your-service>.onrender.com/api/:path*" }
]
```

and on Render set `COOKIE_SECURE=true` (default). Alternatively open the Render URL directly — the Spring app serves the same frontend itself.

## Security notes
BCrypt(12) hashing, server-side sessions with fixation protection, CSRF tokens, strict CSP (`default-src 'self'`, no inline scripts/styles), X-Frame-Options DENY, nosniff, Referrer-Policy, Permissions-Policy, generic login errors, per-identifier + per-IP throttling (in-memory, per instance), role checks on every endpoint plus ownership checks in the service layer, parameterised SQL only, sort/filter allow-lists, file signature checks, attachments served with `nosniff` and sandbox CSP, CSV formula neutralisation, no stack traces in errors, only `/actuator/health` exposed. No credentials are committed — everything comes from environment variables.

## Licences
Chart.js (MIT) and Lucide (ISC) — see `src/main/resources/static/vendor/THIRD-PARTY-LICENSES.txt`.
