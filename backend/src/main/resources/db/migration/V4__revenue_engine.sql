-- ==============================================================================
-- V4__revenue_engine.sql
-- ApexGym Phase 2: Revenue Engine Schema
-- Subscriptions, Payment Gateways, Invoices, Webhooks, and Dunning
-- ==============================================================================

-- 1. Extend member_subscriptions for complete lifecycle, auto-renewal, and proration
ALTER TABLE member_subscriptions ADD COLUMN IF NOT EXISTS auto_renew BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE member_subscriptions ADD COLUMN IF NOT EXISTS billing_cycle VARCHAR(50) NOT NULL DEFAULT 'MONTHLY';
ALTER TABLE member_subscriptions ADD COLUMN IF NOT EXISTS current_period_start DATE;
ALTER TABLE member_subscriptions ADD COLUMN IF NOT EXISTS current_period_end DATE;
ALTER TABLE member_subscriptions ADD COLUMN IF NOT EXISTS freeze_start_date DATE;
ALTER TABLE member_subscriptions ADD COLUMN IF NOT EXISTS freeze_end_date DATE;
ALTER TABLE member_subscriptions ADD COLUMN IF NOT EXISTS freeze_reason VARCHAR(255);
ALTER TABLE member_subscriptions ADD COLUMN IF NOT EXISTS cancel_at_period_end BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE member_subscriptions ADD COLUMN IF NOT EXISTS cancelled_at TIMESTAMP;
ALTER TABLE member_subscriptions ADD COLUMN IF NOT EXISTS cancellation_reason VARCHAR(255);
ALTER TABLE member_subscriptions ADD COLUMN IF NOT EXISTS gateway_customer_id VARCHAR(255);
ALTER TABLE member_subscriptions ADD COLUMN IF NOT EXISTS gateway_subscription_id VARCHAR(255);
ALTER TABLE member_subscriptions ADD COLUMN IF NOT EXISTS payment_method_token VARCHAR(255);

-- 2. Extend payments for gateway references and currency
ALTER TABLE payments ADD COLUMN IF NOT EXISTS gateway VARCHAR(50) DEFAULT 'MANUAL';
ALTER TABLE payments ADD COLUMN IF NOT EXISTS transaction_id VARCHAR(255);
ALTER TABLE payments ADD COLUMN IF NOT EXISTS status VARCHAR(50) DEFAULT 'COMPLETED';
ALTER TABLE payments ADD COLUMN IF NOT EXISTS currency VARCHAR(10) DEFAULT 'USD';

-- 3. Saved Payment Methods (Tokenization: PCI-DSS compliant - zero card data on server)
CREATE TABLE IF NOT EXISTS saved_payment_methods (
    id UUID PRIMARY KEY,
    member_profile_id UUID NOT NULL REFERENCES member_profiles(id) ON DELETE CASCADE,
    gateway VARCHAR(50) NOT NULL,
    payment_method_token VARCHAR(255) NOT NULL,
    gateway_customer_token VARCHAR(255),
    card_brand VARCHAR(50),
    card_last4 VARCHAR(10),
    exp_month INT,
    exp_year INT,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 4. Invoices
CREATE TABLE IF NOT EXISTS invoices (
    id UUID PRIMARY KEY,
    invoice_number VARCHAR(100) NOT NULL UNIQUE,
    member_profile_id UUID NOT NULL REFERENCES member_profiles(id) ON DELETE CASCADE,
    subscription_id UUID REFERENCES member_subscriptions(id) ON DELETE SET NULL,
    payment_id UUID REFERENCES payments(id) ON DELETE SET NULL,
    subtotal NUMERIC(10, 2) NOT NULL,
    tax_amount NUMERIC(10, 2) NOT NULL DEFAULT 0.00,
    discount_amount NUMERIC(10, 2) NOT NULL DEFAULT 0.00,
    total_amount NUMERIC(10, 2) NOT NULL,
    currency VARCHAR(10) NOT NULL DEFAULT 'USD',
    status VARCHAR(50) NOT NULL DEFAULT 'PAID',
    issue_date TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    due_date TIMESTAMP,
    paid_at TIMESTAMP,
    pdf_path VARCHAR(500),
    notes TEXT
);

-- 5. Invoice Line Items (supports subscriptions, plan upgrades, prorations, add-ons)
CREATE TABLE IF NOT EXISTS invoice_line_items (
    id UUID PRIMARY KEY,
    invoice_id UUID NOT NULL REFERENCES invoices(id) ON DELETE CASCADE,
    description VARCHAR(255) NOT NULL,
    quantity INT NOT NULL DEFAULT 1,
    unit_price NUMERIC(10, 2) NOT NULL,
    amount NUMERIC(10, 2) NOT NULL,
    is_prorated_credit BOOLEAN NOT NULL DEFAULT FALSE
);

-- 6. Webhook Events (Idempotency and Signature Auditing)
CREATE TABLE IF NOT EXISTS webhook_events (
    id UUID PRIMARY KEY,
    gateway VARCHAR(50) NOT NULL,
    event_id VARCHAR(255) NOT NULL,
    idempotency_key VARCHAR(255),
    event_type VARCHAR(100) NOT NULL,
    payload TEXT NOT NULL,
    status VARCHAR(50) NOT NULL DEFAULT 'RECEIVED',
    processed_at TIMESTAMP,
    error_message TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_gateway_event UNIQUE (gateway, event_id)
);

-- 7. Dunning Attempts (Automated retry schedule for failed subscription renewals)
CREATE TABLE IF NOT EXISTS dunning_attempts (
    id UUID PRIMARY KEY,
    subscription_id UUID NOT NULL REFERENCES member_subscriptions(id) ON DELETE CASCADE,
    invoice_id UUID REFERENCES invoices(id) ON DELETE SET NULL,
    attempt_number INT NOT NULL DEFAULT 1,
    max_attempts INT NOT NULL DEFAULT 3,
    attempt_date TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    next_retry_date DATE,
    status VARCHAR(50) NOT NULL DEFAULT 'SCHEDULED',
    failure_reason TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- Indexes for high performance
CREATE INDEX IF NOT EXISTS idx_subs_status ON member_subscriptions(status);
CREATE INDEX IF NOT EXISTS idx_subs_auto_renew ON member_subscriptions(auto_renew, current_period_end);
CREATE INDEX IF NOT EXISTS idx_saved_pm_member ON saved_payment_methods(member_profile_id);
CREATE INDEX IF NOT EXISTS idx_invoices_member ON invoices(member_profile_id);
CREATE INDEX IF NOT EXISTS idx_invoices_number ON invoices(invoice_number);
CREATE INDEX IF NOT EXISTS idx_invoices_status ON invoices(status);
CREATE INDEX IF NOT EXISTS idx_webhook_status ON webhook_events(status);
CREATE INDEX IF NOT EXISTS idx_webhook_idemp ON webhook_events(idempotency_key);
CREATE INDEX IF NOT EXISTS idx_dunning_status ON dunning_attempts(status, next_retry_date);

