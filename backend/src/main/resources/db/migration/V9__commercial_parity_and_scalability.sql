-- =================================================================================
-- V9: Commercial Parity (Waivers, QR/Occupancy, PT Sessions)
--     + Scalability Indexes for High Member Volume
-- =================================================================================

-- 1. Check-in floor occupancy tracking (optional check-out timestamp)
ALTER TABLE check_ins ADD COLUMN IF NOT EXISTS check_out_time TIMESTAMP;

-- 2. Digital Liability Waivers & PAR-Q Health Screening
CREATE TABLE IF NOT EXISTS waiver_signatures (
    id UUID PRIMARY KEY,
    member_profile_id UUID NOT NULL REFERENCES member_profiles(id) ON DELETE CASCADE,
    waiver_version VARCHAR(30) NOT NULL DEFAULT '2026-v1',
    signed_full_name VARCHAR(200) NOT NULL,
    emergency_contact_name VARCHAR(100),
    emergency_contact_phone VARCHAR(50),
    medical_conditions TEXT,
    parq_cleared BOOLEAN NOT NULL DEFAULT TRUE,
    accepted_terms BOOLEAN NOT NULL DEFAULT TRUE,
    ip_address VARCHAR(64),
    signed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_waiver_member_version UNIQUE (member_profile_id, waiver_version)
);

-- 3. 1-on-1 Personal Training (PT) Packages & Sessions
CREATE TABLE IF NOT EXISTS pt_packages (
    id UUID PRIMARY KEY,
    member_profile_id UUID NOT NULL REFERENCES member_profiles(id) ON DELETE CASCADE,
    trainer_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    package_name VARCHAR(120) NOT NULL,
    total_sessions INT NOT NULL,
    remaining_sessions INT NOT NULL,
    price_paid NUMERIC(10, 2) NOT NULL,
    currency VARCHAR(10) NOT NULL DEFAULT 'KES',
    payment_method VARCHAR(30) NOT NULL DEFAULT 'CASH',
    transaction_id VARCHAR(100),
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    expires_at DATE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS pt_sessions (
    id UUID PRIMARY KEY,
    pt_package_id UUID NOT NULL REFERENCES pt_packages(id) ON DELETE CASCADE,
    member_profile_id UUID NOT NULL REFERENCES member_profiles(id) ON DELETE CASCADE,
    trainer_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    scheduled_at TIMESTAMP NOT NULL,
    duration_minutes INT NOT NULL DEFAULT 60,
    status VARCHAR(30) NOT NULL DEFAULT 'SCHEDULED',
    notes TEXT,
    completed_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 4. Scalability Indexes for High User/Record Counts
CREATE INDEX IF NOT EXISTS idx_users_role_status ON users(role, status);
CREATE INDEX IF NOT EXISTS idx_subs_member_end ON member_subscriptions(member_profile_id, end_date);
CREATE INDEX IF NOT EXISTS idx_subs_status_end ON member_subscriptions(status, end_date);
CREATE INDEX IF NOT EXISTS idx_check_ins_checkout ON check_ins(check_out_time);
CREATE INDEX IF NOT EXISTS idx_workout_logs_member_date ON workout_logs(member_profile_id, logged_date);
CREATE INDEX IF NOT EXISTS idx_body_metrics_member_date ON body_metrics(member_profile_id, recorded_date);
CREATE INDEX IF NOT EXISTS idx_class_bookings_sched_status ON class_bookings(schedule_id, status);
CREATE INDEX IF NOT EXISTS idx_pt_packages_member ON pt_packages(member_profile_id, status);
CREATE INDEX IF NOT EXISTS idx_pt_sessions_trainer_time ON pt_sessions(trainer_user_id, scheduled_at);
CREATE INDEX IF NOT EXISTS idx_pt_sessions_member_time ON pt_sessions(member_profile_id, scheduled_at);
