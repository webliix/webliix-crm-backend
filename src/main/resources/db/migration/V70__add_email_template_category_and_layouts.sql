-- V70: Categorize email templates, add editable sender_name, and support category-level layouts

ALTER TABLE email_templates
    ADD COLUMN IF NOT EXISTS category VARCHAR(40) NOT NULL DEFAULT 'AUTOMATED',
    ADD COLUMN IF NOT EXISTS sender_name VARCHAR(120);

-- Backfill categories for all existing templates
UPDATE email_templates
SET category = 'SUPPORT'
WHERE template_key IN (
    'lead-inquiry-acknowledgment',
    'veytable-lead-thank-you',
    'ticket-created',
    'ticket-assigned',
    'ticket-resolved'
);

UPDATE email_templates
SET category = 'MANUAL'
WHERE template_key IN (
    'client-broadcast',
    'client-direct-message',
    'lead-direct-message',
    'newsletter-broadcast'
);

UPDATE email_templates
SET category = 'NOTIFICATION'
WHERE template_key IN (
    'system-notification',
    'lead-created',
    'payroll-generated'
);

UPDATE email_templates
SET category = 'AUTOMATED'
WHERE category IS NULL
   OR category NOT IN ('AUTOMATED', 'SUPPORT', 'MANUAL', 'NOTIFICATION');

-- Backfill default sender display names where blank
UPDATE email_templates
SET sender_name = CASE
    WHEN LOWER(COALESCE(sender_email, '')) LIKE '%support%' THEN 'Webliix Support'
    ELSE 'Webliix Team'
END
WHERE sender_name IS NULL OR TRIM(sender_name) = '';

-- Clear auto-seeded verbatim copies of global header/footer so templates inherit category/global layouts
UPDATE email_templates
SET header_html = NULL
WHERE header_html IS NOT NULL
  AND header_html LIKE '%v1788210409/logo.png%'
  AND header_html LIKE '%background-color: #0f172a; padding: 22px 30px%';

UPDATE email_templates
SET footer_html = NULL
WHERE footer_html IS NOT NULL
  AND footer_html LIKE '%Webliix Hub • Enterprise Client & Management Platform%'
  AND footer_html LIKE '%Galaxy Blue Sapphire Plaza%';

-- Clean duplicated legacy [TOKEN]{{TOKEN}} markers in existing rows
UPDATE email_templates
SET html_content = REPLACE(
        REPLACE(
            REPLACE(
                REPLACE(
                    REPLACE(
                        REPLACE(
                            REPLACE(
                                REPLACE(html_content, '[CUSTOMER_NAME]{{CLIENT_NAME}}', '{{CLIENT_NAME}}'),
                                '[INVOICE_ID]{{INVOICE_NUMBER}}', '{{INVOICE_NUMBER}}'
                            ),
                            '[AMOUNT]{{AMOUNT}}', '{{AMOUNT}}'
                        ),
                        '[DUE_DATE]{{DUE_DATE}}', '{{DUE_DATE}}'
                    ),
                    '[QUOTATION_ID]{{QUOTATION_NUMBER}}', '{{QUOTATION_NUMBER}}'
                ),
                '[AMOUNT]{{TOTAL_AMOUNT}}', '{{TOTAL_AMOUNT}}'
            ),
            '[CONTACT_NAME]{{NAME}}', '{{NAME}}'
        ),
        '[EMAIL]{{EMAIL}}', '{{EMAIL}}'
    )
WHERE html_content IS NOT NULL;
