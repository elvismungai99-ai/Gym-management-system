# Gym Management System with Users Monitoring

A modern, enterprise-grade full-stack web application designed for fitness centers, personal trainers, and gym members. Built with **Spring Boot 3 (Java 25)**, **React (TypeScript + Vite + Tailwind CSS)**, and **PostgreSQL**.

---

## Key Features

1. **Front-Desk Quick Check-in**:
   - Rapid search by member name, phone number, or member code (e.g. `GYM-1001`).
   - Instant visual validation badges: **Active** (Green), **Expiring Soon** (Amber), **Expired** (Red).
   - One-click check-in logging with daily attendance feed and live statistics.

2. **Membership Plans & Hybrid Payment Ledger**:
   - Configurable subscription tiers (Monthly, Quarterly, Annual).
   - Record reception payments (Cash, Card, Bank Transfer) with automated digital invoice receipts.
   - Renewal reminders and expired membership tracking.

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
- **Java 25** or later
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

## Default Demo Credentials

| Role | Email | Password | Access Details |
| :--- | :--- | :--- | :--- |
| **Admin** | `admin@gym.com` | `admin123` | Full dashboard, Front-Desk check-in, Members & Billing |
| **Trainer** | `trainer@gym.com` | `trainer123` | Client list, Workout routine assignment |
| **Member** | `member@gym.com` | `member123` | Personal workouts, metric logger, progress charts |
