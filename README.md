# Gym Management System with Users Monitoring

A modern, enterprise-grade full-stack web application designed for fitness centers, personal trainers, and gym members. Built with **Spring Boot 3 (Java 21)**, **React (TypeScript + Vite + Tailwind CSS)**, and **PostgreSQL**.

---

## Key Features

1. **Front-Desk Quick Check-in**:
   - Rapid search by member name, phone number, or member code (e.g. `GYM-1001`).
   - Instant visual validation badges: **Active** (Green), **Expiring Soon** (Amber), **Expired** (Red).
   - One-click check-in logging with daily attendance feed and live statistics.

2. **Membership Plans & Payments (M-Pesa + Cash)**:
   - Plans priced in Kenyan Shillings (whole shillings).
   - **M-Pesa STK Push**: a PIN prompt is sent to the member's phone from the front desk or the member portal; the membership activates once Safaricom confirms payment.
   - **Cash** recorded at the front desk, or an **M-Pesa code** for members who paid the Paybill/Till directly (each code can be used once).
   - Automatic PDF invoices, prorated plan upgrades, renewal reminder emails.

3. **Trainer Workout Builder**:
   - Structured routine creator with customizable sets, target reps, rest times, and target weights.
   - Comprehensive exercise library segmented by muscle group.

4. **Member Fitness Monitoring & Analytics**:
   - Members log completed workout sessions and track historical volume.
   - Body metric progression tracker (weight, body fat %, chest, waist, arms) with interactive trend charts.
   - Attendance streaks and visit history.

5. **Role-Based Access Control (RBAC)**:
   - `ROLE_ADMIN`: Full access to billing, members, plans, staff, and overall gym analytics.
   - `ROLE_TRAINER`: Manage assigned clients, build workout routines, and review client fitness progress.
   - `ROLE_MEMBER`: View personal routine, log workouts, record body metrics, and check visit streaks.

---

## Quick Start Guide

### Prerequisites
- **Java 21** or later
- **Node.js 20+** and **Yarn** / **npm**
- *(Optional)* **Docker & Docker Compose** (for containerized PostgreSQL)

### 1. Database
The application comes pre-configured with two execution profiles:
- **`dev` (Default)**: Uses an embedded in-memory database in PostgreSQL compatibility mode. **Requires zero external installation or Docker setup.**
- **`postgres` (Production)**: Uses standard PostgreSQL on port 5432.
  ```bash
  docker compose up -d
  ```

### 2. Run Backend (Spring Boot 3)
```bash
cd backend
mvn clean spring-boot:run
# Backend will start on http://localhost:8080
```

### 3. Run Frontend (React + Vite)
```bash
cd frontend
yarn install
yarn dev
# Frontend will start on http://localhost:5173
```

---

## M-Pesa Setup (Daraja)

1. Create an app at [developer.safaricom.co.ke](https://developer.safaricom.co.ke) with the **M-Pesa Express (Lipa Na M-Pesa Online)** product.
2. `cp backend/.env.example backend/.env` and fill in the Consumer Key, Consumer Secret, Shortcode and Passkey.
3. Restart the backend. **M-Pesa prompt** now appears at the front desk and in the member portal.

No public URL is needed: the server checks each payment with Safaricom (STK Query) every few seconds while the
screen is open, and every 30 seconds in the background. Without credentials the system runs cash-only.

---

## First Run

There are no built-in demo accounts. On a fresh database the sign-in page opens the
**System Bootstrap** form: create the master Super Administrator there, then invite staff
from *Admin Management → Staff* and let members self-register.

In the `dev` profile, emails (verification, password reset, invitations) are printed to
the backend log instead of being sent.

---

## Security Model (Phase 3)

| Area | Control |
| :--- | :--- |
| Sessions | 15-min access token held **in memory only**; 7-day refresh token in an `HttpOnly`, `SameSite=Strict`, path-scoped cookie. Refresh tokens rotate on every use; replaying an old one revokes every session for that user and is audited. |
| Authorization | Role checks on every endpoint plus ownership checks (members can only touch their own subscriptions, invoices, metrics). Admins cannot mint Super Admins or other Admins. |
| Payments | Cash (staff only) and M-Pesa only. A membership is activated only after Safaricom's STK Query confirms the payment, under a row lock (exactly once). Duplicate prompts within 90s are refused; M-Pesa codes can't be reused. |
| M-Pesa callbacks | Optional. Require a secret URL token (`MPESA_CALLBACK_TOKEN`) and optional IP allowlist; a callback can never activate a membership by itself (always re-confirmed with Daraja). |
| Check-in | Expired/frozen/unpaid members are refused; admins may override with a mandatory, audited reason. Duplicate scans within 10 minutes are rejected. |
| Hardening | Strict CSP and security headers, rate limiting that ignores spoofed `X-Forwarded-For`, 1 MB body limit, generic error messages, no password hashes in JSON, H2 console only in `dev`. |
| Startup guard | Outside `dev`, the API refuses to boot with the default JWT secret, wildcard CORS, insecure cookies, or a public M-Pesa callback without a strong token. |

### Verification

```bash
# Backend verification suites (security, revenue engine, Phase 3 hardening)
cd backend && mvn -q test-compile
# run com.gym.SecurityVerificationRunner, RevenueEngineVerificationRunner,
# and SecurityHardeningVerificationRunner with the test classpath

# Live penetration checks against a fresh dev server on :8080
python3 scripts/pentest.py
```

---

## Production Deployment

```bash
cp .env.example .env        # fill in real secrets (openssl rand -base64 48)
docker compose -f docker-compose.prod.yml --env-file .env up -d --build
```

The stack runs PostgreSQL and the API on a private network; only the nginx web tier
(security headers, SPA, `/api` reverse proxy) publishes a port. Terminate TLS in front of
it and then enable the HSTS header in `frontend/nginx.conf`.

| Variable | Purpose |
| :--- | :--- |
| `JWT_SECRET` | ≥ 32 random bytes. Required. |
| `FRONTEND_URL` | Public site URL; also the only allowed CORS origin. |
| `DB_PASSWORD` | PostgreSQL password. |
| `SMTP_*`, `MAIL_FROM` | Transactional email (password reset, invitations, payment notices). |
| `TRUSTED_PROXIES` | IPs/CIDRs allowed to set `X-Forwarded-For` (default: Docker network). |
| `MPESA_CONSUMER_KEY`, `MPESA_CONSUMER_SECRET`, `MPESA_SHORTCODE`, `MPESA_PASSKEY` | Daraja credentials. Leave empty for cash-only. |
| `MPESA_ENVIRONMENT` | `sandbox` or `production`. |
| `MPESA_CALLBACK_URL`, `MPESA_CALLBACK_TOKEN` | Optional public callback; payments are confirmed by polling either way. |
| `VITE_CURRENCY` | Display currency for prices, e.g. `KES`. |
| `SCHEDULING_ENABLED` | Set `false` on extra API replicas so billing jobs run once. |
