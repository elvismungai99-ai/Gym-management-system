-- ==============================================================================
-- V1__initial_schema.sql
-- ApexGym Core Schema
-- Compatible with PostgreSQL and H2 (PostgreSQL compatibility mode)
-- ==============================================================================

-- 1. Users Table
CREATE TABLE IF NOT EXISTS users (
    id UUID PRIMARY KEY,
    email VARCHAR(255) NOT NULL UNIQUE,
    password VARCHAR(255) NOT NULL,
    first_name VARCHAR(100) NOT NULL,
    last_name VARCHAR(100) NOT NULL,
    phone VARCHAR(50),
    role VARCHAR(50) NOT NULL,
    status VARCHAR(50) NOT NULL DEFAULT 'ACTIVE',
    email_verified BOOLEAN NOT NULL DEFAULT FALSE,
    avatar_url VARCHAR(500),
    failed_login_attempts INT NOT NULL DEFAULT 0,
    lockout_until TIMESTAMP,
    token_version BIGINT NOT NULL DEFAULT 1,
    last_login_at TIMESTAMP,
    created_at TIMESTAMP,
    updated_at TIMESTAMP
);

-- 2. Member Profiles Table
CREATE TABLE IF NOT EXISTS member_profiles (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL UNIQUE REFERENCES users(id) ON DELETE CASCADE,
    member_code VARCHAR(50) NOT NULL UNIQUE,
    date_of_birth DATE,
    gender VARCHAR(20),
    emergency_contact_name VARCHAR(100),
    emergency_contact_phone VARCHAR(50),
    assigned_trainer_id UUID REFERENCES users(id) ON DELETE SET NULL,
    join_date DATE NOT NULL DEFAULT CURRENT_DATE
);

-- 3. Membership Plans Catalog
CREATE TABLE IF NOT EXISTS membership_plans (
    id UUID PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    description TEXT,
    duration_days INT NOT NULL,
    price NUMERIC(10, 2) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    is_popular BOOLEAN NOT NULL DEFAULT FALSE
);

-- 4. Member Subscriptions
CREATE TABLE IF NOT EXISTS member_subscriptions (
    id UUID PRIMARY KEY,
    member_profile_id UUID NOT NULL REFERENCES member_profiles(id) ON DELETE CASCADE,
    plan_id UUID NOT NULL REFERENCES membership_plans(id),
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    status VARCHAR(50) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP
);

-- 5. Payments & Invoices
CREATE TABLE IF NOT EXISTS payments (
    id UUID PRIMARY KEY,
    member_profile_id UUID NOT NULL REFERENCES member_profiles(id) ON DELETE CASCADE,
    subscription_id UUID REFERENCES member_subscriptions(id) ON DELETE SET NULL,
    amount NUMERIC(10, 2) NOT NULL,
    payment_method VARCHAR(50) NOT NULL,
    invoice_number VARCHAR(100) NOT NULL UNIQUE,
    payment_date TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    recorded_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    notes TEXT
);

-- 6. Check-ins
CREATE TABLE IF NOT EXISTS check_ins (
    id UUID PRIMARY KEY,
    member_profile_id UUID NOT NULL REFERENCES member_profiles(id) ON DELETE CASCADE,
    check_in_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    checked_in_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    notes TEXT
);

-- 7. Exercise Library
CREATE TABLE IF NOT EXISTS exercises (
    id UUID PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    muscle_group VARCHAR(50) NOT NULL,
    equipment VARCHAR(100),
    instructions TEXT,
    video_url VARCHAR(500)
);

-- 8. Workout Routines
CREATE TABLE IF NOT EXISTS workout_routines (
    id UUID PRIMARY KEY,
    trainer_id UUID REFERENCES users(id) ON DELETE SET NULL,
    member_profile_id UUID NOT NULL REFERENCES member_profiles(id) ON DELETE CASCADE,
    title VARCHAR(150) NOT NULL,
    day_of_week VARCHAR(20),
    notes TEXT,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP,
    updated_at TIMESTAMP
);

-- 9. Workout Routine Items
CREATE TABLE IF NOT EXISTS workout_routine_items (
    id UUID PRIMARY KEY,
    workout_routine_id UUID NOT NULL REFERENCES workout_routines(id) ON DELETE CASCADE,
    exercise_id UUID NOT NULL REFERENCES exercises(id),
    sets INT NOT NULL,
    target_reps INT NOT NULL,
    target_weight_kg NUMERIC(6, 2),
    rest_seconds INT,
    order_index INT NOT NULL DEFAULT 0
);

-- 10. Workout Logs
CREATE TABLE IF NOT EXISTS workout_logs (
    id UUID PRIMARY KEY,
    member_profile_id UUID NOT NULL REFERENCES member_profiles(id) ON DELETE CASCADE,
    workout_routine_id UUID REFERENCES workout_routines(id) ON DELETE SET NULL,
    logged_date DATE NOT NULL,
    duration_minutes INT,
    notes TEXT,
    created_at TIMESTAMP
);

-- 11. Workout Log Items
CREATE TABLE IF NOT EXISTS workout_log_items (
    id UUID PRIMARY KEY,
    workout_log_id UUID NOT NULL REFERENCES workout_logs(id) ON DELETE CASCADE,
    exercise_id UUID NOT NULL REFERENCES exercises(id),
    set_number INT NOT NULL,
    completed_reps INT NOT NULL,
    actual_weight_kg NUMERIC(6, 2)
);

-- 12. Body Metrics
CREATE TABLE IF NOT EXISTS body_metrics (
    id UUID PRIMARY KEY,
    member_profile_id UUID NOT NULL REFERENCES member_profiles(id) ON DELETE CASCADE,
    recorded_date DATE NOT NULL,
    weight_kg NUMERIC(5, 2),
    body_fat_percentage NUMERIC(4, 1),
    chest_cm NUMERIC(5, 2),
    waist_cm NUMERIC(5, 2),
    hips_cm NUMERIC(5, 2),
    arms_cm NUMERIC(5, 2),
    notes TEXT,
    created_at TIMESTAMP
);

-- Indexes for performance
CREATE INDEX IF NOT EXISTS idx_users_email ON users(email);
CREATE INDEX IF NOT EXISTS idx_member_profiles_user_id ON member_profiles(user_id);
CREATE INDEX IF NOT EXISTS idx_member_profiles_code ON member_profiles(member_code);
CREATE INDEX IF NOT EXISTS idx_member_subscriptions_member ON member_subscriptions(member_profile_id);
CREATE INDEX IF NOT EXISTS idx_payments_member ON payments(member_profile_id);
CREATE INDEX IF NOT EXISTS idx_payments_date ON payments(payment_date);
CREATE INDEX IF NOT EXISTS idx_check_ins_member ON check_ins(member_profile_id);
CREATE INDEX IF NOT EXISTS idx_check_ins_time ON check_ins(check_in_time);

