# ApexGym — Gym Management System with Users Monitoring

A modern, enterprise-grade full-stack web application designed for fitness centers, front-desk staff, personal trainers, and gym members. Built with **Spring Boot 3 (Java 21)**, **React 18 (TypeScript + Vite + Tailwind CSS)**, and **PostgreSQL** with **Flyway** schema migrations (`V1`–`V9`).

---

## Key Features

1. **Front-Desk Check-in, QR Passes & Live Floor Occupancy**:
   - Rapid member search by name, phone number, or member code (e.g. `GYM-1001`).
   - Instant visual validation badges: **Active** (Green), **Expiring Soon** (Amber), **Expired** (Red).
   - **Signed QR Check-In Pass**: Members receive short-lived HMAC-SHA256 QR tokens (`APEXGYM:<memberCode>:<expiresEpochSeconds>:<hexSignature>`, 5-minute TTL) rendered client-side (`QrCodeSvg`) and verified at `/api/v1/check-ins/qr`.
   - **Check-Out & Active Floor Count**: Staff can check members out (`/api/v1/check-ins/{id}/checkout`) and monitor live floor occupancy (`/api/v1/check-ins/active`), alongside the daily check-in feed and trainer clock-in/clock-out attendance register.

2. **Membership Plans & Payments (M-Pesa + Cash)**:
   - Membership plans priced in Kenyan Shillings (`KES`, whole shillings) — managed directly via Membership Tiers and 1-on-1 PT Packages without a separate retail POS module.
   - **M-Pesa STK Push**: Sends a payment prompt directly to the member's phone from the front desk or member portal; activates membership once Safaricom confirms payment.
   - **Cash & Direct Paybill/Till**: Supports cash payments recorded by staff or 10-character M-Pesa confirmation codes (single-use enforced).
   - Automatic PDF invoices, prorated plan upgrades, and renewal reminder emails.

3. **Group Class Scheduling, Recurring Sessions & Waitlists**:
   - Create and edit studio classes (`GymClass`) and generate single or multi-week recurring schedules (`repeatWeeks`).
   - Enforces capacity limits with automatic waitlist enrollment and automatic promotion (with email notifications) when a booked member cancels.
   - Supports full schedule cancellation notifications, class rosters, and staff/trainer attendance marking (`/api/v1/classes/bookings/{id}/attendance`).

4. **1-on-1 Personal Training (PT) Packages & Sessions**:
   - Create and manage PT session packs assigned to a member and trainer (`/api/v1/pt/packages`), supporting Cash or validated 10-character M-Pesa receipt codes.
   - Schedule and manage 1-on-1 PT sessions (`/api/v1/pt/sessions`) with status updates (scheduled, completed, cancelled) and remaining-session tracking.

5. **Digital Liability Waivers & PAR-Q Health Screening**:
   - Versioned digital waiver workflow (`2026-v1`) capturing full legal name, emergency contact details, medical conditions, PAR-Q clearance, and terms acceptance (`/api/v1/members/my/waiver`) with signed timestamp and resolved client IP address.
   - Member self-service profile updates (`/api/v1/members/my/profile`).

6. **Trainer Workout Builder & Member Fitness Monitoring**:
   - **Trainer Workout Builder**: Structured routine creator with customizable sets, target reps, rest times, target weights, exercise library segmented by muscle group, and trainer client insights (`TrainerClientInsights`).
   - **Workout Logger, Streaks & PRs**: Members log completed workouts and track historical volume, workout streaks, and personal records (`/api/v1/monitoring/workout-stats/member/{memberProfileId}`).
   - **Body Metrics & Progress Charts**: Track weight, body fat %, chest, waist, and arm measurements with interactive Recharts trend visualizations.

7. **Executive BI & Retention Analytics**:
   - Admin analytics endpoint (`/api/v1/dashboard/analytics`) and dashboard tab (`AnalyticsRetentionTab`) featuring monthly revenue trends, peak check-in hours, active plan distribution, and at-risk/inactive member identification.

8. **Role-Based Access Control (RBAC) & Authentication UX**:
   - `ROLE_SUPER_ADMIN`: Bootstrap owner with full administrative control, audit log visibility, and staff management.
   - `ROLE_ADMIN`: Access to billing, members, plans, PT packages, analytics, check-ins, and staff workflows (cannot mint Admins or Super Admins).
   - `ROLE_TRAINER`: Manage assigned clients, build workout routines, mark class attendance, manage PT sessions, and review client fitness progress.
   - `ROLE_MEMBER`: Access personal QR check-in pass, digital waiver, class bookings, PT packages/sessions, workout routines, workout/metric logs, and invoices.
   - Accessible show/hide password toggle (`PasswordInput`) across login, password reset, and invite acceptance forms.

---

## Architecture & Scalability Highlights

- **Flyway Migrations (`V1`–`V9`)**: Versioned relational schema managed cleanly in `backend/src/main/resources/db/migration/`. `V9__commercial_parity_and_scalability.sql` adds `check_ins.check_out_time`, `waiver_signatures`, `pt_packages`, `pt_sessions`, and **10 composite/targeted indexes** across `users`, `member_subscriptions`, `check_ins`, `workout_logs`, `body_metrics`, `class_bookings`, `pt_packages`, and `pt_sessions`.
- **N+1 Query Elimination & Database-Side Aggregations**: Member lists, check-in feeds, and class schedules use batch repository lookups and DB-side `COUNT` queries instead of per-row loading or full-table Java filtering.
- **Trusted Proxy IP Resolution**: `AuditService` uses `ClientIpResolver` so audit records capture verified client IPs without trusting spoofed headers.

---

## Quick Start Guide

### Prerequisites
- **Java 21** or later
- **Node.js 20+** and **Yarn** / **npm**
- *(Optional)* **Docker & Docker Compose** (for containerized PostgreSQL)

### 1. Database
The application supports two execution profiles:
- **`dev` (Default)**: Uses an embedded H2 database in PostgreSQL compatibility mode. **Requires zero external installation or Docker setup.**
- **`postgres` (Production / Local Postgres)**: Uses PostgreSQL on port `5432`.
  ```bash
  docker compose up -d
  ```

### 2. Run Backend (Spring Boot 3)
```bash
cd backend
mvn clean spring-boot:run
# Or against PostgreSQL:
# mvn clean spring-boot:run -Dspring-boot.run.profiles=postgres
# Backend starts on http://localhost:8080
```

### 3. Run Frontend (React + Vite)
```bash
cd frontend
yarn install
yarn dev
# Frontend starts on http://localhost:5173 (proxies /api to :8080)
```

---

## M-Pesa Setup (Daraja)

1. Create an app at [developer.safaricom.co.ke](https://developer.safaricom.co.ke) with the **M-Pesa Express (Lipa Na M-Pesa Online)** product.
2. Copy `backend/.env.example` to `backend/.env` and fill in the Consumer Key, Consumer Secret, Shortcode, and Passkey:
   ```bash
   cp backend/.env.example backend/.env
   ```
3. Restart the backend. **M-Pesa prompt** now appears at the front desk and in the member portal.

No public URL is needed: the server checks each payment with Safaricom (STK Query) every few seconds while the screen is open, and every 30 seconds in the background. Without credentials, the system runs cash-only (plus manual 10-character M-Pesa receipt entry where supported).

---

## First Run

There are no built-in demo accounts. On a fresh database, the sign-in page opens the **System Bootstrap** form: create the master Super Administrator there, then invite staff from *Admin Dashboard → Staff* and let members register or check in.

In the `dev` profile, transactional emails (verification, password reset, staff invitations, waitlist promotions, cancellations) are logged to the backend console instead of being dispatched via SMTP.

---

## Security Model

| Area | Control |
| :--- | :--- |
| Sessions | 15-min access token held **in memory only**; 7-day refresh token in an `HttpOnly`, `SameSite=Strict`, path-scoped cookie. Refresh tokens rotate on every use; replaying an old one revokes every session for that user and is audited. |
| Authorization | Role checks (`@PreAuthorize`) on every endpoint plus ownership checks (members can only access their own subscriptions, QR passes, waivers, invoices, and metrics). Admins cannot mint Super Admins or other Admins. |
| Payments | Cash (staff only) and M-Pesa only. A membership is activated only after Safaricom's STK Query confirms the payment, under a row lock (exactly once). Duplicate prompts within 90s are refused; M-Pesa codes cannot be reused. |
| Check-in & QR | HMAC-SHA256 signed QR passes expire in 5 minutes; expired/frozen/unpaid members are refused unless an admin overrides with a mandatory, audited reason. Duplicate scans within 10 minutes are rejected. |
| M-Pesa callbacks | Optional. Require a secret URL token (`MPESA_CALLBACK_TOKEN`) and optional IP allowlist; a callback can never activate a membership by itself (always re-confirmed with Daraja). |
| Hardening | Strict CSP and security headers, rate limiting that ignores spoofed `X-Forwarded-For` (`ClientIpResolver`), 1 MB body limit, generic error messages, no password hashes in JSON, H2 console only in `dev`. |
| Startup guard | Outside `dev`, the API refuses to boot with the default JWT secret, wildcard CORS, insecure cookies, or a public M-Pesa callback without a strong token. |

---

## Verification & CI

```bash
# Run all JUnit 5 verification suites and the PostgreSQL integration suite (44 tests across 7 classes)
cd backend && mvn test

# Frontend typecheck and production bundle build
cd frontend && yarn build

# Live penetration checks against a fresh dev server on :8080
python3 scripts/pentest.py
```

Backend test suites included:
- `PostgresIntegrationTest` (full `V1`–`V9` Flyway + Hibernate PostgreSQL validation & end-to-end API flows)
- `CommercialParityVerificationTest`
- `ClassSchedulingVerificationTest`
- `MpesaPaymentVerificationTest`
- `RevenueEngineVerificationTest`
- `SecurityHardeningVerificationTest`
- `SecurityVerificationTest`

GitHub Actions CI (`.github/workflows/ci.yml`) runs both the backend PostgreSQL test suite (using `.github/maven-settings.xml` to mirror Maven Central via Google GCS and enable HTTP retries) and the frontend `yarn build` check on pushes/PRs to `main`.

---

## Production Deployment

```bash
cp .env.example .env        # fill in real secrets (openssl rand -base64 48)
docker compose -f docker-compose.prod.yml --env-file .env up -d --build
```

The stack runs PostgreSQL and the API on a private network; only the nginx web tier (security headers, SPA, `/api` reverse proxy) publishes a port. Terminate TLS in front of it and then enable the HSTS header in `frontend/nginx.conf`.

| Variable | Purpose |
| :--- | :--- |
| `JWT_SECRET` | ≥ 32 random bytes. Required (also signs QR check-in passes). |
| `FRONTEND_URL` | Public site URL; also the only allowed CORS origin. |
| `DB_PASSWORD` | PostgreSQL password. |
| `SMTP_*`, `MAIL_FROM` | Transactional email (password reset, invitations, payment & class notices). |
| `TRUSTED_PROXIES` | IPs/CIDRs allowed to set `X-Forwarded-For` (default: Docker network). |
| `MPESA_CONSUMER_KEY`, `MPESA_CONSUMER_SECRET`, `MPESA_SHORTCODE`, `MPESA_PASSKEY` | Daraja credentials. Leave empty for cash-only. |
| `MPESA_ENVIRONMENT` | `sandbox` or `production`. |
| `MPESA_CALLBACK_URL`, `MPESA_CALLBACK_TOKEN` | Optional public callback; payments are confirmed by polling either way. |
| `VITE_CURRENCY` | Display currency for prices, e.g. `KES`. |
| `SCHEDULING_ENABLED` | Set `false` on extra API replicas so billing/reminder jobs run once. |
