-- V71: Customer currency & timezone support, real user_sessions tracking table, and default general settings

-- 1. Customer preferred currency & timezone
ALTER TABLE customers
    ADD COLUMN IF NOT EXISTS preferred_currency VARCHAR(10),
    ADD COLUMN IF NOT EXISTS timezone VARCHAR(100);

UPDATE customers
SET preferred_currency = CASE
    WHEN UPPER(COALESCE(country, '')) IN ('INDIA', 'IN', 'IND') THEN 'INR'
    ELSE 'USD'
END
WHERE preferred_currency IS NULL OR TRIM(preferred_currency) = '';

UPDATE customers
SET timezone = CASE
    WHEN UPPER(COALESCE(country, '')) IN ('INDIA', 'IN', 'IND') THEN 'Asia/Kolkata'
    ELSE 'UTC'
END
WHERE timezone IS NULL OR TRIM(timezone) = '';

-- 2. Real active session tracking table for CRM, Client Portal & Employee Portal
CREATE TABLE IF NOT EXISTS user_sessions (
    id BIGSERIAL PRIMARY KEY,
    session_id VARCHAR(64) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL,
    user_email VARCHAR(255) NOT NULL,
    portal VARCHAR(30) NOT NULL DEFAULT 'CRM',
    device_name VARCHAR(150),
    browser VARCHAR(120),
    os VARCHAR(100),
    ip_address VARCHAR(80),
    user_agent VARCHAR(512),
    login_at TIMESTAMP NOT NULL,
    last_active_at TIMESTAMP NOT NULL,
    expires_at TIMESTAMP,
    revoked BOOLEAN NOT NULL DEFAULT FALSE,
    revoked_at TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_user_sessions_user_id ON user_sessions(user_id);
CREATE INDEX IF NOT EXISTS idx_user_sessions_email ON user_sessions(user_email);

-- 3. Default General System Settings (idempotent insert)
INSERT INTO system_settings (setting_key, setting_value, setting_group, data_type, description, editable, created_at, updated_at)
SELECT 'app.name', 'Webliix Hub Enterprise', 'GENERAL', 'STRING', 'Application Display Name', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM system_settings WHERE setting_key = 'app.name');

INSERT INTO system_settings (setting_key, setting_value, setting_group, data_type, description, editable, created_at, updated_at)
SELECT 'app.support_email', 'support@webliix.com', 'GENERAL', 'STRING', 'Support & Inquiries Email', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM system_settings WHERE setting_key = 'app.support_email');

INSERT INTO system_settings (setting_key, setting_value, setting_group, data_type, description, editable, created_at, updated_at)
SELECT 'app.default_currency', 'INR', 'GENERAL', 'STRING', 'Default CRM Reporting Currency', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM system_settings WHERE setting_key = 'app.default_currency');

INSERT INTO system_settings (setting_key, setting_value, setting_group, data_type, description, editable, created_at, updated_at)
SELECT 'app.timezone', 'Asia/Kolkata', 'GENERAL', 'STRING', 'Default System Timezone', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM system_settings WHERE setting_key = 'app.timezone');

INSERT INTO system_settings (setting_key, setting_value, setting_group, data_type, description, editable, created_at, updated_at)
SELECT 'app.storage_provider', 'Cloudinary CDN / Local', 'GENERAL', 'STRING', 'Active Asset Storage Driver', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM system_settings WHERE setting_key = 'app.storage_provider');
