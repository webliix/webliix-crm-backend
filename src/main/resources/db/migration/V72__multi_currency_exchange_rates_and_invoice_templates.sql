-- V72: Multi-currency invoices & quotations with historical INR conversion snapshots,
-- configurable exchange rates, invoice document template config, email layout cleanup, and employee portal RBAC fix.

-- 1. Invoices: Multi-currency and historical INR conversion tracking
ALTER TABLE invoices
    ADD COLUMN IF NOT EXISTS currency VARCHAR(10),
    ADD COLUMN IF NOT EXISTS exchange_rate_to_inr NUMERIC(19, 6),
    ADD COLUMN IF NOT EXISTS inr_total_amount NUMERIC(19, 2),
    ADD COLUMN IF NOT EXISTS inr_paid_amount NUMERIC(19, 2),
    ADD COLUMN IF NOT EXISTS inr_pending_amount NUMERIC(19, 2),
    ADD COLUMN IF NOT EXISTS exchange_rate_date DATE,
    ADD COLUMN IF NOT EXISTS exchange_rate_source VARCHAR(100);

UPDATE invoices
SET currency = COALESCE(
    NULLIF(TRIM((SELECT p.currency FROM projects p WHERE p.id = invoices.project_id)), ''),
    NULLIF(TRIM((SELECT c.preferred_currency FROM customers c WHERE c.id = invoices.customer_id)), ''),
    CASE
        WHEN UPPER(COALESCE((SELECT c.country FROM customers c WHERE c.id = invoices.customer_id), 'INDIA')) IN ('INDIA', 'IN', 'IND') THEN 'INR'
        ELSE 'USD'
    END
)
WHERE currency IS NULL OR TRIM(currency) = '';

UPDATE invoices
SET exchange_rate_to_inr = CASE UPPER(COALESCE(currency, 'INR'))
    WHEN 'INR' THEN 1.000000
    WHEN 'USD' THEN 85.000000
    WHEN 'EUR' THEN 92.000000
    WHEN 'GBP' THEN 108.000000
    WHEN 'AED' THEN 23.150000
    WHEN 'AUD' THEN 55.000000
    WHEN 'CAD' THEN 61.500000
    WHEN 'SGD' THEN 63.500000
    ELSE 1.000000
END
WHERE exchange_rate_to_inr IS NULL;

UPDATE invoices
SET inr_total_amount = ROUND(COALESCE(total_amount, 0) * COALESCE(exchange_rate_to_inr, 1), 2),
    inr_paid_amount = ROUND(COALESCE(paid_amount, 0) * COALESCE(exchange_rate_to_inr, 1), 2),
    inr_pending_amount = ROUND(COALESCE(pending_amount, 0) * COALESCE(exchange_rate_to_inr, 1), 2),
    exchange_rate_date = COALESCE(issue_date, CURRENT_DATE),
    exchange_rate_source = COALESCE(exchange_rate_source, 'Migration Backfill')
WHERE inr_total_amount IS NULL;

-- 2. Quotations: Multi-currency support
ALTER TABLE quotations
    ADD COLUMN IF NOT EXISTS currency VARCHAR(10),
    ADD COLUMN IF NOT EXISTS exchange_rate_to_inr NUMERIC(19, 6);

UPDATE quotations
SET currency = COALESCE(
    NULLIF(TRIM((SELECT p.currency FROM projects p WHERE p.id = quotations.project_id)), ''),
    NULLIF(TRIM((SELECT c.preferred_currency FROM customers c WHERE c.id = quotations.customer_id)), ''),
    'INR'
)
WHERE currency IS NULL OR TRIM(currency) = '';

UPDATE quotations
SET exchange_rate_to_inr = CASE UPPER(COALESCE(currency, 'INR'))
    WHEN 'INR' THEN 1.000000
    WHEN 'USD' THEN 85.000000
    WHEN 'EUR' THEN 92.000000
    WHEN 'GBP' THEN 108.000000
    WHEN 'AED' THEN 23.150000
    WHEN 'AUD' THEN 55.000000
    WHEN 'CAD' THEN 61.500000
    WHEN 'SGD' THEN 63.500000
    ELSE 1.000000
END
WHERE exchange_rate_to_inr IS NULL;

-- 3. Default Exchange Rates in system_settings (editable in CRM Settings)
INSERT INTO system_settings (setting_key, setting_value, setting_group, data_type, description, editable, created_at, updated_at)
SELECT 'currency.rate.USD_TO_INR', '85.00', 'FINANCE', 'NUMBER', 'USD to INR Exchange Rate for Reporting & Billing', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM system_settings WHERE setting_key = 'currency.rate.USD_TO_INR');

INSERT INTO system_settings (setting_key, setting_value, setting_group, data_type, description, editable, created_at, updated_at)
SELECT 'currency.rate.EUR_TO_INR', '92.00', 'FINANCE', 'NUMBER', 'EUR to INR Exchange Rate', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM system_settings WHERE setting_key = 'currency.rate.EUR_TO_INR');

INSERT INTO system_settings (setting_key, setting_value, setting_group, data_type, description, editable, created_at, updated_at)
SELECT 'currency.rate.GBP_TO_INR', '108.00', 'FINANCE', 'NUMBER', 'GBP to INR Exchange Rate', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM system_settings WHERE setting_key = 'currency.rate.GBP_TO_INR');

INSERT INTO system_settings (setting_key, setting_value, setting_group, data_type, description, editable, created_at, updated_at)
SELECT 'currency.rate.AED_TO_INR', '23.15', 'FINANCE', 'NUMBER', 'AED to INR Exchange Rate', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM system_settings WHERE setting_key = 'currency.rate.AED_TO_INR');

INSERT INTO system_settings (setting_key, setting_value, setting_group, data_type, description, editable, created_at, updated_at)
SELECT 'currency.rate.AUD_TO_INR', '55.00', 'FINANCE', 'NUMBER', 'AUD to INR Exchange Rate', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM system_settings WHERE setting_key = 'currency.rate.AUD_TO_INR');

INSERT INTO system_settings (setting_key, setting_value, setting_group, data_type, description, editable, created_at, updated_at)
SELECT 'currency.rate.CAD_TO_INR', '61.50', 'FINANCE', 'NUMBER', 'CAD to INR Exchange Rate', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM system_settings WHERE setting_key = 'currency.rate.CAD_TO_INR');

INSERT INTO system_settings (setting_key, setting_value, setting_group, data_type, description, editable, created_at, updated_at)
SELECT 'currency.rate.SGD_TO_INR', '63.50', 'FINANCE', 'NUMBER', 'SGD to INR Exchange Rate', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM system_settings WHERE setting_key = 'currency.rate.SGD_TO_INR');

INSERT INTO system_settings (setting_key, setting_value, setting_group, data_type, description, editable, created_at, updated_at)
SELECT 'currency.auto_fetch_enabled', 'true', 'FINANCE', 'BOOLEAN', 'Automatically refresh live FX rates from ECB/Frankfurter when available', true, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM system_settings WHERE setting_key = 'currency.auto_fetch_enabled');

-- 4. Clean up obsolete SeedDataLoader duplicate password-reset template and remove gradient styling
DELETE FROM email_templates WHERE template_key IN ('PASSWORD_RESET', 'WELCOME_EMAIL', 'INVOICE_SENT', 'PAYMENT_RECEIVED');

UPDATE email_templates
SET html_content = REPLACE(html_content, 'background: linear-gradient(145deg, #131f33 0%, #0c1524 100%);', 'background-color: #131f33;')
WHERE html_content LIKE '%linear-gradient%';

UPDATE email_templates
SET sample_variables = '{{NAME}}, {{EMAIL}}, {{OTP}}, {{EXPIRATION_MINUTES}}, {{RESET_URL}}',
    description = 'Verification OTP code and optional one-click reset link sent for password recovery'
WHERE template_key = 'forgot-password-otp';

-- 6. Guarantee leads.requirements & leads.notes use unlimited TEXT in PostgreSQL
ALTER TABLE leads
    ALTER COLUMN requirements TYPE TEXT,
    ALTER COLUMN notes TYPE TEXT;

-- 5. Ensure staff department roles can access the Employee Portal cleanly
INSERT INTO role_permissions (role_id, permission_id, scope, created_at)
SELECT r.id, p.id, 'OWN', CURRENT_TIMESTAMP
FROM roles r
JOIN permissions p ON p.code = 'EMPLOYEE_PORTAL_ACCESS'
WHERE UPPER(r.name) IN ('MANAGER', 'HR', 'ACCOUNTS', 'SALES', 'SUPPORT', 'MARKETING')
  AND NOT EXISTS (
      SELECT 1 FROM role_permissions rp WHERE rp.role_id = r.id AND rp.permission_id = p.id
  );
