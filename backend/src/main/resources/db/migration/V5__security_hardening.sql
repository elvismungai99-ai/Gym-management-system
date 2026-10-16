-- ==============================================================================
-- V5__security_hardening.sql
-- ApexGym Phase 3: Security Hardening & Access Control
-- Refresh-token rotation, audited check-in overrides, collision-free invoice numbers
-- ==============================================================================

-- 1. Server-side refresh token registry (rotation + reuse detection)
--    Only a SHA-256 hash of the token identifier is stored; a database leak cannot
--    be replayed as a valid session.
CREATE TABLE IF NOT EXISTS refresh_tokens (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash VARCHAR(128) NOT NULL UNIQUE,
    family_id UUID NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    revoked_at TIMESTAMP,
    replaced_by_id UUID,
    revoke_reason VARCHAR(50),
    created_ip VARCHAR(64),
    user_agent VARCHAR(255),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_refresh_tokens_user ON refresh_tokens(user_id);
CREATE INDEX IF NOT EXISTS idx_refresh_tokens_family ON refresh_tokens(family_id);
CREATE INDEX IF NOT EXISTS idx_refresh_tokens_expiry ON refresh_tokens(expires_at);

-- 2. Check-in access enforcement: record manager overrides for audit
ALTER TABLE check_ins ADD COLUMN IF NOT EXISTS access_override BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE check_ins ADD COLUMN IF NOT EXISTS override_reason VARCHAR(255);

-- 3. Monotonic invoice numbering (replaces time-based numbers that could collide)
CREATE SEQUENCE IF NOT EXISTS invoice_number_seq START WITH 1000 INCREMENT BY 1;

-- 4. Webhook lookups by gateway subscription id (replaces full-table scans)
CREATE INDEX IF NOT EXISTS idx_subs_gateway_sub_id ON member_subscriptions(gateway_subscription_id);
CREATE INDEX IF NOT EXISTS idx_check_ins_member_time ON check_ins(member_profile_id, check_in_time);
