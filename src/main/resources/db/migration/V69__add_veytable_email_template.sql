-- V69: Add Veytable restaurant lead inquiry thank-you email template to email_templates

INSERT INTO email_templates (
    template_key,
    subject,
    html_content,
    plain_text_content,
    sender_email,
    header_html,
    footer_html,
    is_active,
    description,
    sample_variables,
    version,
    created_at,
    updated_at
)
SELECT
    'veytable-lead-thank-you',
    'Thank you for contacting Veytable – Restaurant Inquiry Received',
    '<div style="background-color: #0d1522; padding: 36px 28px; font-family: -apple-system, BlinkMacSystemFont, ''Segoe UI'', Roboto, Helvetica, Arial, sans-serif; color: #f1f5f9; border-left: 1px solid rgba(56, 189, 248, 0.2); border-right: 1px solid rgba(56, 189, 248, 0.2);"><div style="display: inline-block; background-color: rgba(56, 189, 248, 0.12); color: #38bdf8; border: 1px solid rgba(56, 189, 248, 0.35); font-size: 11px; font-weight: 700; padding: 4px 14px; border-radius: 999px; text-transform: uppercase; letter-spacing: 0.08em; margin-bottom: 16px;">Veytable &bull; Restaurant Inquiry Confirmed</div><h1 style="margin: 0 0 12px 0; color: #ffffff; font-size: 24px; font-weight: 800; letter-spacing: -0.02em; line-height: 1.3;">Thank You, {{NAME}}!</h1><p style="margin: 0 0 22px 0; color: #94a3b8; font-size: 15px; line-height: 1.65;">We have received your enquiry for <strong style="color: #f8fafc;">{{RESTAURANT_NAME}}</strong>. Our restaurant technology team is reviewing your requirements and will connect with you promptly.</p><div style="background: linear-gradient(145deg, #131f33 0%, #0c1524 100%); border: 1px solid rgba(148, 163, 184, 0.18); border-radius: 10px; padding: 22px 24px; margin: 24px 0;"><h3 style="margin: 0 0 14px 0; color: #38bdf8; font-size: 13px; font-weight: 800; text-transform: uppercase; letter-spacing: 0.06em;">Enquiry Summary</h3><table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="font-size: 14px; border-collapse: collapse;"><tr><td style="padding: 7px 0; color: #94a3b8; width: 140px; font-weight: 500;">Restaurant:</td><td style="padding: 7px 0; color: #ffffff; font-weight: 700;">{{RESTAURANT_NAME}}</td></tr><tr><td style="padding: 7px 0; color: #94a3b8; font-weight: 500;">Contact Name:</td><td style="padding: 7px 0; color: #ffffff; font-weight: 600;">{{NAME}}</td></tr><tr><td style="padding: 7px 0; color: #94a3b8; font-weight: 500;">Work Email:</td><td style="padding: 7px 0; color: #ffffff; font-weight: 600;">{{EMAIL}}</td></tr><tr><td style="padding: 7px 0; color: #94a3b8; font-weight: 500;">Phone Number:</td><td style="padding: 7px 0; color: #ffffff; font-weight: 600;">{{PHONE}}</td></tr><tr><td style="padding: 7px 0; color: #94a3b8; font-weight: 500; vertical-align: top;">Notes / Needs:</td><td style="padding: 7px 0; color: #e2e8f0; font-weight: 400; line-height: 1.5;">{{MESSAGE}}</td></tr></table></div><div style="margin: 26px 0 20px 0; padding-left: 14px; border-left: 3px solid #38bdf8;"><h4 style="margin: 0 0 6px 0; color: #ffffff; font-size: 14px; font-weight: 700;">What happens next?</h4><p style="margin: 0; color: #94a3b8; font-size: 13px; line-height: 1.6;">A Veytable hospitality specialist will review your table layout and reservation workflow needs, then reach out via email or phone within 1 business day.</p></div><p style="margin: 24px 0 0 0; color: #64748b; font-size: 12px;">Reply directly to this email or write to contact@webliix.com.</p></div>',
    'Thank you for contacting Veytable regarding {{RESTAURANT_NAME}}. We have received your inquiry and our team will get in touch shortly.',
    'noreply@webliix.com',
    NULL,
    NULL,
    true,
    'Automated thank-you email sent to restaurant owner/manager who submitted an inquiry on veytable.webliix.com',
    '{{NAME}}, {{RESTAURANT_NAME}}, {{EMAIL}}, {{PHONE}}, {{MESSAGE}}',
    1,
    NOW(),
    NOW()
WHERE NOT EXISTS (
    SELECT 1 FROM email_templates WHERE template_key = 'veytable-lead-thank-you'
);
