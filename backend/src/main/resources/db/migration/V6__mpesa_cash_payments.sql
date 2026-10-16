-- ==============================================================================
-- V6__mpesa_cash_payments.sql
-- ApexGym Phase 4: M-Pesa (Daraja STK Push) + Cash only
-- Removes card/Stripe artefacts and adds the M-Pesa payment request ledger.
-- ==============================================================================

-- 1. Card tokenisation and card-retry (dunning) are no longer used
DROP TABLE IF EXISTS saved_payment_methods;
DROP TABLE IF EXISTS dunning_attempts;

DROP INDEX IF EXISTS idx_subs_gateway_sub_id;
ALTER TABLE member_subscriptions DROP COLUMN IF EXISTS gateway_customer_id;
ALTER TABLE member_subscriptions DROP COLUMN IF EXISTS gateway_subscription_id;
ALTER TABLE member_subscriptions DROP COLUMN IF EXISTS payment_method_token;

-- 2. Kenyan Shilling is the operating currency
ALTER TABLE payments ALTER COLUMN currency SET DEFAULT 'KES';
ALTER TABLE invoices ALTER COLUMN currency SET DEFAULT 'KES';

-- 3. Every STK push prompt sent to a member's phone, and its outcome
CREATE TABLE IF NOT EXISTS mpesa_payment_requests (
    id UUID PRIMARY KEY,
    checkout_request_id VARCHAR(100) NOT NULL UNIQUE,
    merchant_request_id VARCHAR(100),
    member_profile_id UUID NOT NULL REFERENCES member_profiles(id) ON DELETE CASCADE,
    purpose VARCHAR(30) NOT NULL,
    plan_id UUID REFERENCES membership_plans(id),
    subscription_id UUID REFERENCES member_subscriptions(id) ON DELETE SET NULL,
    amount NUMERIC(10, 2) NOT NULL,
    phone VARCHAR(15) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    result_code INT,
    result_desc VARCHAR(255),
    mpesa_receipt VARCHAR(20) UNIQUE,
    paid_amount NUMERIC(10, 2),
    payment_id UUID REFERENCES payments(id) ON DELETE SET NULL,
    initiated_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    last_checked_at TIMESTAMP,
    completed_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_mpesa_req_status ON mpesa_payment_requests(status, created_at);
CREATE INDEX IF NOT EXISTS idx_mpesa_req_member ON mpesa_payment_requests(member_profile_id, created_at);

-- 4. Manually recorded M-Pesa receipt codes must be unique (no double-crediting)
CREATE INDEX IF NOT EXISTS idx_payments_transaction ON payments(transaction_id);
