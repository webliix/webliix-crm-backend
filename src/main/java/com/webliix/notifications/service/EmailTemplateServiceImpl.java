package com.webliix.notifications.service;

import com.webliix.notifications.dto.*;
import com.webliix.notifications.entity.EmailTemplate;
import com.webliix.notifications.repository.EmailTemplateRepository;
import com.webliix.settings.entity.SystemSetting;
import com.webliix.settings.repository.SystemSettingRepository;
import com.webliix.settings.service.SettingsCacheService;
import com.webliix.shared.exceptions.ResourceNotFoundException;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailTemplateServiceImpl implements EmailTemplateService {

    private final EmailTemplateRepository emailTemplateRepository;
    private final EmailService emailService;
    private final EmailTemplateRenderer emailTemplateRenderer;
    private final SystemSettingRepository systemSettingRepository;
    private final SettingsCacheService settingsCacheService;

    private static final Map<String, TemplateMeta> DEFAULT_TEMPLATES = new LinkedHashMap<>();

    static {
        // --- AUTOMATED EMAILS (Transactional, Auth, Billing, Projects, Onboarding) ---
        DEFAULT_TEMPLATES.put("customer-welcome", new TemplateMeta(
                "AUTOMATED",
                "Welcome to Webliix Client Portal – Account Credentials ({{CUSTOMER_CODE}})",
                "Sent to client contact when converted from a lead or provisioned",
                "{{NAME}}, {{CLIENT_NAME}}, {{COMPANY_NAME}}, {{CUSTOMER_CODE}}, {{EMAIL}}, {{PASSWORD}}, {{LOGIN_URL}}",
                "noreply@webliix.com",
                "Webliix Team"
        ));
        DEFAULT_TEMPLATES.put("employee-welcome", new TemplateMeta(
                "AUTOMATED",
                "Welcome to Webliix – Your Employee Account Credentials",
                "Sent to employee when staff account is provisioned",
                "{{NAME}}, {{EMPLOYEE_NAME}}, {{EMPLOYEE_CODE}}, {{EMAIL}}, {{PASSWORD}}, {{DESIGNATION}}, {{DEPARTMENT}}, {{LOGIN_URL}}",
                "noreply@webliix.com",
                "Webliix HR & Operations"
        ));
        DEFAULT_TEMPLATES.put("email-verification-otp", new TemplateMeta(
                "AUTOMATED",
                "Webliix Hub - Email Verification Code",
                "Sent during user sign up to verify email identity",
                "{{NAME}}, {{EMAIL}}, {{OTP}}, {{EXPIRATION_MINUTES}}",
                "noreply@webliix.com",
                "Webliix Security"
        ));
        DEFAULT_TEMPLATES.put("forgot-password-otp", new TemplateMeta(
                "AUTOMATED",
                "Webliix Hub - Password Reset Verification & Recovery Link",
                "Sent when user requests password reset (supports 6-digit OTP and direct click-to-reset link)",
                "{{NAME}}, {{EMAIL}}, {{OTP}}, {{EXPIRATION_MINUTES}}, {{RESET_URL}}",
                "noreply@webliix.com",
                "Webliix Security"
        ));
        DEFAULT_TEMPLATES.put("password-reset-success", new TemplateMeta(
                "AUTOMATED",
                "Webliix Hub - Password Reset Successful",
                "Confirmation email that password was changed",
                "{{NAME}}, {{EMAIL}}, {{LOGIN_URL}}",
                "noreply@webliix.com",
                "Webliix Security"
        ));
        DEFAULT_TEMPLATES.put("invoice-generated", new TemplateMeta(
                "AUTOMATED",
                "New Invoice #{{INVOICE_NUMBER}} Generated – Webliix",
                "Sent to customer when billing generates an invoice",
                "{{CLIENT_NAME}}, {{COMPANY_NAME}}, {{INVOICE_NUMBER}}, {{ISSUE_DATE}}, {{DUE_DATE}}, {{AMOUNT}}, {{CURRENCY}}, {{STATUS}}, {{ITEMS_HTML}}, {{PORTAL_URL}}",
                "noreply@webliix.com",
                "Webliix Billing"
        ));
        DEFAULT_TEMPLATES.put("invoice-paid", new TemplateMeta(
                "AUTOMATED",
                "Payment Receipt for Invoice #{{INVOICE_NUMBER}} – Webliix",
                "Official receipt sent when client payment is recorded or approved",
                "{{CLIENT_NAME}}, {{COMPANY_NAME}}, {{INVOICE_NUMBER}}, {{AMOUNT}}, {{PENDING_AMOUNT}}, {{PAID_DATE}}, {{PAYMENT_METHOD}}, {{PORTAL_URL}}",
                "noreply@webliix.com",
                "Webliix Finance"
        ));
        DEFAULT_TEMPLATES.put("invoice-reminder", new TemplateMeta(
                "AUTOMATED",
                "Payment Due Notice - Invoice {{INVOICE_NUMBER}}",
                "Sent to client when invoice is approaching due date or overdue",
                "{{CLIENT_NAME}}, {{COMPANY_NAME}}, {{INVOICE_NUMBER}}, {{AMOUNT}}, {{DUE_DATE}}, {{PORTAL_URL}}",
                "noreply@webliix.com",
                "Webliix Finance"
        ));
        DEFAULT_TEMPLATES.put("quotation-sent", new TemplateMeta(
                "AUTOMATED",
                "Quotation Proposal - {{QUOTATION_NUMBER}}",
                "Formal estimate proposal or scheduled follow-up sent to client",
                "{{CLIENT_NAME}}, {{COMPANY_NAME}}, {{QUOTATION_NUMBER}}, {{TOTAL_AMOUNT}}, {{VALID_DATE}}, {{PORTAL_URL}}",
                "noreply@webliix.com",
                "Webliix Solutions"
        ));
        DEFAULT_TEMPLATES.put("project-created", new TemplateMeta(
                "AUTOMATED",
                "Webliix Project Initiated: {{PROJECT_NAME}}",
                "Sent to client when a new project workspace is initiated",
                "{{CLIENT_NAME}}, {{COMPANY_NAME}}, {{PROJECT_NAME}}, {{TITLE}}, {{MESSAGE}}, {{PORTAL_URL}}",
                "noreply@webliix.com",
                "Webliix Engineering"
        ));
        DEFAULT_TEMPLATES.put("project-status-updated", new TemplateMeta(
                "AUTOMATED",
                "Project Update [{{PROJECT_NAME}}] - {{STATUS}}",
                "Sent to client when engineering logs a milestone or status update",
                "{{CLIENT_NAME}}, {{PROJECT_NAME}}, {{TITLE}}, {{MESSAGE}}, {{PROGRESS}}, {{STATUS}}, {{PORTAL_URL}}",
                "noreply@webliix.com",
                "Webliix Engineering"
        ));
        DEFAULT_TEMPLATES.put("newsletter-welcome", new TemplateMeta(
                "AUTOMATED",
                "Welcome to Webliix Updates & Insights!",
                "Sent to subscriber upon joining the newsletter list",
                "{{EMAIL}}, {{NAME}}, {{UNSUBSCRIBE_URL}}",
                "noreply@webliix.com",
                "Webliix Editorial"
        ));
        DEFAULT_TEMPLATES.put("welcome-email", new TemplateMeta(
                "AUTOMATED",
                "Welcome to Webliix Hub - Getting Started",
                "Platform onboarding overview sent to newly provisioned users",
                "{{NAME}}, {{EMAIL}}, {{LOGIN_URL}}",
                "noreply@webliix.com",
                "Webliix Team"
        ));
        DEFAULT_TEMPLATES.put("job-application-received", new TemplateMeta(
                "AUTOMATED",
                "Application Received ({{DESIGNATION}}) – Careers at Webliix",
                "Automated confirmation sent to career/job/internship applicant upon submitting application",
                "{{NAME}}, {{DESIGNATION}}, {{JOB_TITLE}}, {{DEPARTMENT}}, {{EXPERIENCE}}, {{LOCATION}}, {{PORTFOLIO_URL}}, {{RESUME_LINK}}, {{MESSAGE}}, {{DATE}}",
                "careers@webliix.com",
                "Webliix Careers"
        ));
        DEFAULT_TEMPLATES.put("partner-application-received", new TemplateMeta(
                "AUTOMATED",
                "Partner Registration Received ({{DESIGNATION}}) – Webliix Partner Network",
                "Automated confirmation sent to Strategic Growth & Referral Partner applicant",
                "{{NAME}}, {{DESIGNATION}}, {{JOB_TITLE}}, {{LOCATION}}, {{PAYOUT_METHOD}}, {{PAYOUT_DETAILS}}, {{CLIENT_LEAD}}, {{MESSAGE}}, {{DATE}}",
                "contact@webliix.com",
                "Webliix Partner Network"
        ));

        // --- SUPPORT EMAILS (Inquiries, Veytable & Helpdesk) ---
        DEFAULT_TEMPLATES.put("lead-inquiry-acknowledgment", new TemplateMeta(
                "SUPPORT",
                "Thank you for contacting Webliix – Project Inquiry Received",
                "Automated confirmation reply sent to visitor after submitting website inquiry",
                "{{NAME}}, {{SERVICE}}, {{COMPANY}}, {{REQUIREMENTS}}, {{INQUIRY_DATE}}",
                "support@webliix.com",
                "Webliix Support"
        ));
        DEFAULT_TEMPLATES.put("veytable-lead-thank-you", new TemplateMeta(
                "SUPPORT",
                "Thank you for contacting Veytable – Restaurant Inquiry Received",
                "Automated thank-you email sent to restaurant owner/manager from veytable.webliix.com",
                "{{NAME}}, {{YOUR_NAME}}, {{RESTAURANT_NAME}}, {{EMAIL}}, {{PHONE}}, {{MESSAGE}}, {{DATE}}",
                "support@webliix.com",
                "Veytable by Webliix"
        ));
        DEFAULT_TEMPLATES.put("ticket-created", new TemplateMeta(
                "SUPPORT",
                "Support Ticket Opened ({{TICKET_NUMBER}}) - Webliix Helpdesk",
                "Sent to client and support desk when new ticket is opened",
                "{{CLIENT_NAME}}, {{TICKET_NUMBER}}, {{TITLE}}, {{PRIORITY}}, {{STATUS}}, {{PORTAL_URL}}",
                "support@webliix.com",
                "Webliix Support"
        ));
        DEFAULT_TEMPLATES.put("ticket-assigned", new TemplateMeta(
                "SUPPORT",
                "Support Ticket Assigned ({{TICKET_NUMBER}}) - Webliix Helpdesk",
                "Sent to staff engineer when ticket is assigned",
                "{{STAFF_NAME}}, {{ASSIGNEE_NAME}}, {{TICKET_NUMBER}}, {{TITLE}}, {{PRIORITY}}, {{ASSIGNED_BY}}",
                "support@webliix.com",
                "Webliix Support"
        ));
        DEFAULT_TEMPLATES.put("ticket-resolved", new TemplateMeta(
                "SUPPORT",
                "Support Ticket Resolved ({{TICKET_NUMBER}}) - Webliix Helpdesk",
                "Sent to client and team when ticket issue is resolved",
                "{{CLIENT_NAME}}, {{TICKET_NUMBER}}, {{TITLE}}, {{STAFF_NAME}}, {{MESSAGE}}",
                "support@webliix.com",
                "Webliix Support"
        ));

        // --- MANUAL & CAMPAIGN EMAILS (CRM Direct Compose & Broadcasts) ---
        DEFAULT_TEMPLATES.put("lead-direct-message", new TemplateMeta(
                "MANUAL",
                "Webliix Solutions – Follow-up regarding your project inquiry",
                "Direct email sent from CRM Lead modal or custom recipient composer",
                "{{LEAD_NAME}}, {{NAME}}, {{CLIENT_NAME}}, {{COMPANY_NAME}}, {{SUBJECT}}, {{MESSAGE}}, {{CTA_TEXT}}, {{CTA_URL}}",
                "contact@webliix.com",
                "Webliix Solutions"
        ));
        DEFAULT_TEMPLATES.put("job-direct-message", new TemplateMeta(
                "MANUAL",
                "Update regarding your {{APPLICATION_TYPE}} application ({{POSITION}}) – Webliix",
                "Direct email sent from CRM Jobs section to Career candidates or Growth Partners",
                "{{NAME}}, {{POSITION}}, {{APPLICATION_TYPE}}, {{SUBJECT}}, {{MESSAGE}}, {{CTA_TEXT}}, {{CTA_URL}}",
                "careers@webliix.com",
                "Webliix Talent & Partner Desk"
        ));
        DEFAULT_TEMPLATES.put("client-direct-message", new TemplateMeta(
                "MANUAL",
                "Update regarding your Webliix account - {{COMPANY_NAME}}",
                "Direct correspondence composed in CRM and sent to a specific client",
                "{{CLIENT_NAME}}, {{COMPANY_NAME}}, {{SUBJECT}}, {{MESSAGE}}, {{CTA_TEXT}}, {{CTA_URL}}",
                "contact@webliix.com",
                "Webliix Client Team"
        ));
        DEFAULT_TEMPLATES.put("client-broadcast", new TemplateMeta(
                "MANUAL",
                "Important Update - Webliix Client Services",
                "Mass announcement broadcast email sent to active clients from CRM",
                "{{CLIENT_NAME}}, {{COMPANY_NAME}}, {{TITLE}}, {{SUBJECT}}, {{MESSAGE}}, {{CTA_TEXT}}, {{CTA_URL}}",
                "contact@webliix.com",
                "Webliix Announcements"
        ));
        DEFAULT_TEMPLATES.put("newsletter-broadcast", new TemplateMeta(
                "MANUAL",
                "{{SUBJECT}}",
                "HTML broadcast edition sent to active newsletter subscribers from CRM",
                "{{NAME}}, {{EMAIL}}, {{TITLE}}, {{SUBJECT}}, {{MESSAGE}}, {{UNSUBSCRIBE_URL}}",
                "contact@webliix.com",
                "Webliix Editorial"
        ));

        // --- NOTIFICATION & INTERNAL SYSTEM EMAILS ---
        DEFAULT_TEMPLATES.put("system-notification", new TemplateMeta(
                "NOTIFICATION",
                "{{TITLE}}",
                "Generic system & workflow email notification template",
                "{{TITLE}}, {{SUBJECT}}, {{MESSAGE}}",
                "noreply@webliix.com",
                "Webliix Notifications"
        ));
        DEFAULT_TEMPLATES.put("lead-created", new TemplateMeta(
                "NOTIFICATION",
                "New Inbound Lead Received - {{NAME}}",
                "Internal notification email when a website inquiry is captured",
                "{{LEAD_ID}}, {{NAME}}, {{COMPANY}}, {{EMAIL}}, {{PHONE}}, {{SOURCE}}, {{SERVICE}}, {{REQUIREMENTS}}",
                "noreply@webliix.com",
                "Webliix CRM Alerts"
        ));
        DEFAULT_TEMPLATES.put("payroll-generated", new TemplateMeta(
                "NOTIFICATION",
                "Monthly Salary Slip Available ({{MONTH}} {{YEAR}}) - Webliix HR",
                "Sent to employee when monthly payroll is processed",
                "{{EMPLOYEE_NAME}}, {{MONTH}}, {{YEAR}}, {{GROSS_AMOUNT}}, {{DEDUCTIONS}}, {{NET_SALARY}}, {{STATUS}}",
                "noreply@webliix.com",
                "Webliix HR"
        ));
    }

    private record TemplateMeta(
            String category,
            String defaultSubject,
            String description,
            String sampleVariables,
            String defaultSender,
            String defaultSenderName
    ) {}

    @PostConstruct
    public void init() {
        seedTemplatesIfEmpty();
    }

    @Override
    public synchronized void seedTemplatesIfEmpty() {
        for (Map.Entry<String, TemplateMeta> entry : DEFAULT_TEMPLATES.entrySet()) {
            String key = entry.getKey();
            TemplateMeta meta = entry.getValue();
            Optional<EmailTemplate> existing = emailTemplateRepository.findByTemplateKey(key);
            if (existing.isEmpty()) {
                String html = emailTemplateRenderer.loadClasspathTemplate(key);
                if (html == null || html.isBlank()) {
                    html = buildFallbackTemplateHtml(meta.defaultSubject, meta.description);
                }
                EmailTemplate template = EmailTemplate.builder()
                        .templateKey(key)
                        .category(meta.category)
                        .subject(meta.defaultSubject)
                        .htmlContent(html)
                        .senderEmail(meta.defaultSender)
                        .senderName(meta.defaultSenderName)
                        // Keep headerHtml/footerHtml null so Category & Global layouts cascade cleanly
                        .headerHtml(null)
                        .footerHtml(null)
                        .description(meta.description)
                        .sampleVariables(meta.sampleVariables)
                        .isActive(true)
                        .version(1)
                        .createdAt(LocalDateTime.now())
                        .updatedAt(LocalDateTime.now())
                        .build();
                emailTemplateRepository.save(template);
                log.info("Seeded default email template: {} [{}] with sender {}", key, meta.category, meta.defaultSender);
            } else {
                EmailTemplate et = existing.get();
                boolean modified = false;
                if (et.getCategory() == null || et.getCategory().isBlank()) {
                    et.setCategory(meta.category);
                    modified = true;
                }
                if (et.getSenderEmail() == null || et.getSenderEmail().isBlank()) {
                    et.setSenderEmail(meta.defaultSender);
                    modified = true;
                }
                if (et.getSenderName() == null || et.getSenderName().isBlank()) {
                    et.setSenderName(meta.defaultSenderName);
                    modified = true;
                }
                if (et.getSampleVariables() == null || et.getSampleVariables().isBlank()) {
                    et.setSampleVariables(meta.sampleVariables);
                    modified = true;
                }
                if (et.getHtmlContent() != null && et.getHtmlContent().contains("Automated notification from Webliix Hub")) {
                    String cpHtml = emailTemplateRenderer.loadClasspathTemplate(key);
                    if (cpHtml != null && !cpHtml.isBlank()) {
                        et.setHtmlContent(cpHtml);
                        modified = true;
                    }
                }
                if (modified) {
                    emailTemplateRepository.save(et);
                }
            }
        }
    }

    @Override
    @Transactional
    public List<EmailTemplateResponse> getAllTemplates() {
        seedTemplatesIfEmpty();
        List<EmailTemplate> list = emailTemplateRepository.findAll();
        list.sort(Comparator.comparing((EmailTemplate t) -> EmailTemplateRenderer.normalizeCategory(t.getCategory()))
                .thenComparing(EmailTemplate::getTemplateKey));
        return list.stream().map(this::toResponse).collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public EmailTemplateResponse getTemplateById(Long id) {
        EmailTemplate t = emailTemplateRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Email template not found: " + id));
        return toResponse(t);
    }

    @Override
    @Transactional(readOnly = true)
    public EmailTemplateResponse getTemplateByKey(String templateKey) {
        EmailTemplate t = emailTemplateRepository.findByTemplateKey(templateKey)
                .orElseThrow(() -> new ResourceNotFoundException("Email template not found: " + templateKey));
        return toResponse(t);
    }

    @Override
    @Transactional
    public EmailTemplateResponse createTemplate(CreateEmailTemplateRequest request) {
        String key = request.getTemplateKey().trim().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9-]+", "-")
                .replaceAll("(^-+|-+$)", "");
        if (key.isBlank()) {
            throw new IllegalArgumentException("Template key must contain alphanumeric characters or hyphens.");
        }
        if (emailTemplateRepository.findByTemplateKey(key).isPresent()) {
            throw new IllegalArgumentException("An email template with key '" + key + "' already exists.");
        }

        String category = EmailTemplateRenderer.normalizeCategory(request.getCategory());
        String senderEmail = (request.getSenderEmail() != null && !request.getSenderEmail().isBlank())
                ? request.getSenderEmail().trim()
                : ("SUPPORT".equals(category) ? "support@webliix.com" : ("MANUAL".equals(category) ? "contact@webliix.com" : "noreply@webliix.com"));
        String senderName = (request.getSenderName() != null && !request.getSenderName().isBlank())
                ? request.getSenderName().trim()
                : (senderEmail.toLowerCase(Locale.ROOT).contains("support") ? "Webliix Support" : "Webliix Team");

        EmailTemplate entity = EmailTemplate.builder()
                .templateKey(key)
                .category(category)
                .subject(request.getSubject().trim())
                .htmlContent(request.getHtmlContent())
                .plainTextContent(request.getPlainTextContent())
                .senderEmail(senderEmail)
                .senderName(senderName)
                .headerHtml(request.getHeaderHtml() != null && !request.getHeaderHtml().isBlank() ? request.getHeaderHtml() : null)
                .footerHtml(request.getFooterHtml() != null && !request.getFooterHtml().isBlank() ? request.getFooterHtml() : null)
                .description(request.getDescription())
                .sampleVariables(request.getSampleVariables())
                .isActive(request.getIsActive() != null ? request.getIsActive() : true)
                .version(1)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();

        EmailTemplate saved = emailTemplateRepository.save(entity);
        log.info("Created new custom email template: {} [{}]", saved.getTemplateKey(), saved.getCategory());
        return toResponse(saved);
    }

    @Override
    @Transactional
    public EmailTemplateResponse updateTemplate(Long id, UpdateEmailTemplateRequest request) {
        EmailTemplate t = emailTemplateRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Email template not found: " + id));

        t.setSubject(request.getSubject());
        t.setHtmlContent(request.getHtmlContent());
        if (request.getCategory() != null && !request.getCategory().isBlank()) {
            t.setCategory(EmailTemplateRenderer.normalizeCategory(request.getCategory()));
        }
        if (request.getPlainTextContent() != null) {
            t.setPlainTextContent(request.getPlainTextContent());
        }
        if (request.getIsActive() != null) {
            t.setIsActive(request.getIsActive());
        }
        if (request.getDescription() != null) {
            t.setDescription(request.getDescription());
        }
        if (request.getSampleVariables() != null) {
            t.setSampleVariables(request.getSampleVariables());
        }
        if (request.getSenderEmail() != null && !request.getSenderEmail().isBlank()) {
            t.setSenderEmail(request.getSenderEmail().trim());
        }
        if (request.getSenderName() != null) {
            t.setSenderName(request.getSenderName().isBlank() ? null : request.getSenderName().trim());
        }
        // Null/blank headerHtml or footerHtml explicitly clears override so category/global layout takes over
        t.setHeaderHtml(request.getHeaderHtml() != null && !request.getHeaderHtml().isBlank() ? request.getHeaderHtml() : null);
        t.setFooterHtml(request.getFooterHtml() != null && !request.getFooterHtml().isBlank() ? request.getFooterHtml() : null);

        t.setVersion(t.getVersion() != null ? t.getVersion() + 1 : 1);
        t.setUpdatedAt(LocalDateTime.now());

        EmailTemplate saved = emailTemplateRepository.save(t);
        log.info("Updated email template: {} [{}] (version {})", saved.getTemplateKey(), saved.getCategory(), saved.getVersion());
        return toResponse(saved);
    }

    @Override
    public GlobalEmailLayoutDto getGlobalLayout() {
        return emailTemplateRenderer.getGlobalLayout();
    }

    @Override
    @Transactional
    public GlobalEmailLayoutDto updateGlobalLayout(GlobalEmailLayoutDto dto) {
        if (dto == null) return getGlobalLayout();
        if (dto.getHeaderHtml() != null) {
            saveOrUpdateLayoutSetting("email.global.header_html", dto.getHeaderHtml());
        }
        if (dto.getFooterHtml() != null) {
            saveOrUpdateLayoutSetting("email.global.footer_html", dto.getFooterHtml());
        }
        settingsCacheService.reloadCache();
        return getGlobalLayout();
    }

    @Override
    public EmailLayoutsResponse getAllLayouts() {
        Map<String, GlobalEmailLayoutDto> categories = new LinkedHashMap<>();
        for (String cat : EmailTemplateRenderer.CATEGORIES) {
            categories.put(cat, emailTemplateRenderer.getCategoryLayoutOverride(cat));
        }
        return EmailLayoutsResponse.builder()
                .globalLayout(getGlobalLayout())
                .categoryLayouts(categories)
                .build();
    }

    @Override
    @Transactional
    public GlobalEmailLayoutDto updateCategoryLayout(String category, GlobalEmailLayoutDto dto) {
        if ("GLOBAL".equalsIgnoreCase(category)) {
            return updateGlobalLayout(dto);
        }
        String norm = EmailTemplateRenderer.normalizeCategory(category);
        if (dto != null) {
            if (dto.getHeaderHtml() != null) {
                saveOrUpdateLayoutSetting("email.category." + norm + ".header_html", dto.getHeaderHtml());
            }
            if (dto.getFooterHtml() != null) {
                saveOrUpdateLayoutSetting("email.category." + norm + ".footer_html", dto.getFooterHtml());
            }
            settingsCacheService.reloadCache();
        }
        return emailTemplateRenderer.getCategoryLayoutOverride(norm);
    }

    private void saveOrUpdateLayoutSetting(String key, String value) {
        SystemSetting s = systemSettingRepository.findBySettingKey(key).orElse(null);
        if (s == null) {
            s = SystemSetting.builder()
                    .settingKey(key)
                    .settingValue(value)
                    .settingGroup("EMAIL")
                    .dataType("HTML")
                    .description("Email Layout Template Fragment")
                    .editable(true)
                    .createdAt(LocalDateTime.now())
                    .updatedAt(LocalDateTime.now())
                    .build();
        } else {
            s.setSettingValue(value);
            s.setUpdatedAt(LocalDateTime.now());
        }
        systemSettingRepository.save(s);
    }

    @Override
    public String renderTemplateWithLayout(String templateKey, Map<String, String> variables) {
        return emailTemplateRenderer.render(templateKey, null, variables).htmlBody();
    }

    @Override
    @Transactional
    public EmailTemplateResponse toggleTemplate(Long id) {
        EmailTemplate t = emailTemplateRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Email template not found: " + id));
        t.setIsActive(!Boolean.TRUE.equals(t.getIsActive()));
        t.setUpdatedAt(LocalDateTime.now());
        return toResponse(emailTemplateRepository.save(t));
    }

    @Override
    public String previewTemplate(Long id, PreviewEmailTemplateRequest request) {
        EmailTemplate t = emailTemplateRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Email template not found: " + id));

        String htmlOverride = (request != null && request.getHtmlContent() != null && !request.getHtmlContent().isBlank())
                ? request.getHtmlContent()
                : null;
        Map<String, String> vars = (request != null && request.getVariables() != null)
                ? request.getVariables()
                : getDefaultSampleVariables(t.getTemplateKey());

        return emailTemplateRenderer.render(t.getTemplateKey(), null, htmlOverride, vars, null, null).htmlBody();
    }

    @Override
    public boolean testSendTemplate(Long id, TestSendEmailTemplateRequest request) {
        EmailTemplate t = emailTemplateRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Email template not found: " + id));

        String subjectOverride = (request.getSubject() != null && !request.getSubject().isBlank())
                ? request.getSubject()
                : "[TEST] " + t.getSubject();

        String htmlOverride = (request.getHtmlContent() != null && !request.getHtmlContent().isBlank())
                ? request.getHtmlContent()
                : null;

        Map<String, String> vars = request.getVariables() != null
                ? request.getVariables()
                : getDefaultSampleVariables(t.getTemplateKey());

        try {
            EmailTemplateRenderer.RenderedEmail rendered = emailTemplateRenderer.render(
                    t.getTemplateKey(),
                    subjectOverride,
                    htmlOverride,
                    vars,
                    t.getSenderEmail(),
                    t.getSenderName()
            );
            emailService.sendWithSender(
                    rendered.senderEmail(),
                    rendered.senderName(),
                    request.getRecipientEmail(),
                    rendered.subject(),
                    rendered.htmlBody()
            );
            return true;
        } catch (Exception ex) {
            log.error("Failed to send test email to {}: {}", request.getRecipientEmail(), ex.getMessage());
            return false;
        }
    }

    @Override
    @Transactional
    public EmailTemplateResponse resetTemplateToDefault(Long id) {
        EmailTemplate t = emailTemplateRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Email template not found: " + id));

        String defaultHtml = emailTemplateRenderer.loadClasspathTemplate(t.getTemplateKey());
        if (defaultHtml == null) {
            throw new IllegalStateException("No default template file found on classpath for: " + t.getTemplateKey());
        }

        TemplateMeta meta = DEFAULT_TEMPLATES.get(t.getTemplateKey());
        if (meta != null) {
            t.setCategory(meta.category);
            t.setSubject(meta.defaultSubject);
            t.setDescription(meta.description);
            t.setSampleVariables(meta.sampleVariables);
            t.setSenderEmail(meta.defaultSender);
            t.setSenderName(meta.defaultSenderName);
        }
        t.setHtmlContent(defaultHtml);
        t.setHeaderHtml(null);
        t.setFooterHtml(null);
        t.setIsActive(true);
        t.setVersion(t.getVersion() != null ? t.getVersion() + 1 : 1);
        t.setUpdatedAt(LocalDateTime.now());

        return toResponse(emailTemplateRepository.save(t));
    }

    // =========================================================================
    // NOTIFICATION RULES MANAGEMENT
    // =========================================================================

    private static final List<NotificationRuleMeta> SYSTEM_NOTIFICATION_RULES = List.of(
            new NotificationRuleMeta("notify.lead.created", "Inbound Lead Inquiries", "Leads & CRM", "When a client submits an inquiry form", "lead-created"),
            new NotificationRuleMeta("notify.veytable.lead", "Veytable Restaurant Inquiry", "Marketing & Growth", "Sent to restaurant owner when inquiry form is submitted on veytable.webliix.com", "veytable-lead-thank-you"),
            new NotificationRuleMeta("notify.lead.inquiry_ack", "Lead Auto-Acknowledgment", "Leads & CRM", "Instant confirmation reply sent to client", "lead-inquiry-acknowledgment"),
            new NotificationRuleMeta("notify.lead.converted", "Lead Converted to Customer", "Leads & CRM", "When a lead is converted into an active client account", "customer-welcome"),
            new NotificationRuleMeta("notify.invoice.created", "Invoice Issued to Client", "Billing & Finance", "When a project invoice is finalized and issued", "invoice-generated"),
            new NotificationRuleMeta("notify.invoice.paid", "Invoice Payment Received", "Billing & Finance", "When an invoice payment is verified and cleared", "invoice-paid"),
            new NotificationRuleMeta("notify.invoice.overdue", "Overdue Invoice Auto-Reminder", "Billing & Finance", "Automated scheduled reminder for approaching or overdue invoices", "invoice-reminder"),
            new NotificationRuleMeta("notify.quotation.sent", "Quotation Proposal Sent", "Billing & Finance", "Formal estimate proposal sent to client", "quotation-sent"),
            new NotificationRuleMeta("notify.project.created", "Project Initiated", "Projects & Milestones", "When a new project is created for a client", "project-created"),
            new NotificationRuleMeta("notify.project.updated", "Project Milestone Update", "Projects & Milestones", "When team posts a milestone progress deliverable", "project-status-updated"),
            new NotificationRuleMeta("notify.ticket.created", "Live Support Ticket Opened", "Support & Helpdesk", "When a client opens a live support ticket", "ticket-created"),
            new NotificationRuleMeta("notify.ticket.assigned", "Support Ticket Assigned", "Support & Helpdesk", "When a ticket is assigned to a support engineer", "ticket-assigned"),
            new NotificationRuleMeta("notify.ticket.resolved", "Support Ticket Resolved", "Support & Helpdesk", "When a ticket is marked resolved or closed", "ticket-resolved"),
            new NotificationRuleMeta("notify.employee.created", "Employee Account Provisioning", "HR & Operations", "Credentials sent when staff account is created", "employee-welcome"),
            new NotificationRuleMeta("notify.payroll.generated", "Monthly Salary Slip", "HR & Operations", "Sent to employee when monthly payroll is processed", "payroll-generated"),
            new NotificationRuleMeta("notify.worklog.submitted", "Daily Employee Work Log", "HR & Operations", "When team members submit daily progress and hours", "system-notification"),
            new NotificationRuleMeta("notify.newsletter.welcome", "Newsletter Welcome", "Marketing & Growth", "Sent to subscriber upon joining mailing list", "newsletter-welcome"),
            new NotificationRuleMeta("notify.career.application", "Career / Job Application Receipt", "Careers & Hiring", "Automated confirmation sent to career or internship applicant", "job-application-received"),
            new NotificationRuleMeta("notify.partner.application", "Partner Program Application Receipt", "Careers & Hiring", "Automated confirmation sent to Strategic Growth & Referral Partner applicant", "partner-application-received"),
            new NotificationRuleMeta("notify.auth.otp", "Account Security & OTP Codes", "Authentication & Security", "Verification codes and password reset tokens", "forgot-password-otp")
    );

    private record NotificationRuleMeta(String baseKey, String name, String category, String description, String templateKey) {}

    @Override
    @Transactional(readOnly = true)
    public NotificationRulesResponse getNotificationRules() {
        boolean globalEmail = getSettingBoolean("notify.global.email_enabled", true);
        boolean globalInApp = getSettingBoolean("notify.global.inapp_enabled", true);

        List<NotificationRulesResponse.NotificationRuleItem> items = new ArrayList<>();
        for (NotificationRuleMeta meta : SYSTEM_NOTIFICATION_RULES) {
            boolean emailEnabled = getSettingBoolean(meta.baseKey + ".email", true);
            boolean inAppEnabled = getSettingBoolean(meta.baseKey + ".inapp", true);

            items.add(NotificationRulesResponse.NotificationRuleItem.builder()
                    .key(meta.baseKey)
                    .name(meta.name)
                    .category(meta.category)
                    .description(meta.description)
                    .emailEnabled(emailEnabled)
                    .inAppEnabled(inAppEnabled)
                    .templateKey(meta.templateKey)
                    .build());
        }

        return NotificationRulesResponse.builder()
                .globalEmailEnabled(globalEmail)
                .globalInAppEnabled(globalInApp)
                .rules(items)
                .build();
    }

    @Override
    @Transactional
    public NotificationRulesResponse updateNotificationRules(UpdateNotificationRulesRequest request) {
        if (request.getGlobalEmailEnabled() != null) {
            saveSetting("notify.global.email_enabled", String.valueOf(request.getGlobalEmailEnabled()));
        }
        if (request.getGlobalInAppEnabled() != null) {
            saveSetting("notify.global.inapp_enabled", String.valueOf(request.getGlobalInAppEnabled()));
        }

        if (request.getRules() != null) {
            for (UpdateNotificationRulesRequest.RuleToggle r : request.getRules()) {
                if (r.getKey() != null) {
                    if (r.getEmailEnabled() != null) {
                        saveSetting(r.getKey() + ".email", String.valueOf(r.getEmailEnabled()));
                    }
                    if (r.getInAppEnabled() != null) {
                        saveSetting(r.getKey() + ".inapp", String.valueOf(r.getInAppEnabled()));
                    }
                }
            }
        }

        settingsCacheService.reloadCache();
        return getNotificationRules();
    }

    private boolean getSettingBoolean(String key, boolean defaultVal) {
        SystemSetting s = settingsCacheService.getByKey(key);
        if (s != null && s.getSettingValue() != null) {
            return "true".equalsIgnoreCase(s.getSettingValue().trim());
        }
        return defaultVal;
    }

    private void saveSetting(String key, String value) {
        Optional<SystemSetting> opt = systemSettingRepository.findBySettingKey(key);
        if (opt.isPresent()) {
            SystemSetting s = opt.get();
            s.setSettingValue(value);
            s.setUpdatedAt(LocalDateTime.now());
            systemSettingRepository.save(s);
        } else {
            SystemSetting s = SystemSetting.builder()
                    .settingKey(key)
                    .settingValue(value)
                    .settingGroup("NOTIFICATIONS")
                    .dataType("BOOLEAN")
                    .editable(true)
                    .createdAt(LocalDateTime.now())
                    .updatedAt(LocalDateTime.now())
                    .build();
            systemSettingRepository.save(s);
        }
    }

    private String buildFallbackTemplateHtml(String title, String description) {
        return "<!DOCTYPE html><html><body style=\"font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif; background-color: #f8fafc; color: #1e293b; padding: 24px;\">" +
                "<div style=\"max-width: 580px; margin: 0 auto; background: #ffffff; border-radius: 8px; border: 1px solid #e2e8f0; padding: 32px;\">" +
                "<h1 style=\"color: #0f172a; font-size: 20px; margin-top: 0;\">" + (title != null ? title : "Webliix Notification") + "</h1>" +
                "<p style=\"color: #64748b; font-size: 14px; line-height: 1.6;\">" + (description != null ? description : "") + "</p>" +
                "<div style=\"background: #f1f5f9; padding: 16px; border-radius: 6px; margin: 20px 0;\">" +
                "<p style=\"margin: 0; font-size: 14px;\">{{MESSAGE}}</p>" +
                "</div>" +
                "<p style=\"color: #94a3b8; font-size: 12px; margin-bottom: 0;\">Automated notification from Webliix Hub • https://webliix.com</p>" +
                "</div></body></html>";
    }

    private Map<String, String> getDefaultSampleVariables(String key) {
        Map<String, String> map = new HashMap<>();
        map.put("NAME", "Aarav Sharma");
        map.put("LEAD_NAME", "Aarav Sharma");
        map.put("YOUR_NAME", "Aarav Sharma");
        map.put("CLIENT_NAME", "Acme Technologies Pvt Ltd");
        map.put("COMPANY_NAME", "Acme Technologies Pvt Ltd");
        map.put("COMPANY", "Acme Technologies Pvt Ltd");
        map.put("CUSTOMER_CODE", "CUST-2026-014");
        map.put("EMPLOYEE_CODE", "EMP-2026-009");
        map.put("RESTAURANT_NAME", "The Olive Grove");
        map.put("EMAIL", "client@example.com");
        map.put("PASSWORD", "Webliix@2026!");
        map.put("LOGIN_URL", "https://login.webliix.com");
        map.put("PORTAL_URL", "https://login.webliix.com");
        map.put("UNSUBSCRIBE_URL", "https://webliix.com");
        map.put("CTA_TEXT", "Open Client Workspace");
        map.put("CTA_URL", "https://login.webliix.com");
        map.put("OTP", "482915");
        map.put("EXPIRATION_MINUTES", "5");
        map.put("RESET_URL", "https://login.webliix.com/login?email=client%40example.com&resetToken=sample_token");
        map.put("DESIGNATION", "Senior Full-Stack Engineer");
        map.put("JOB_TITLE", "Senior Full-Stack Engineer");
        map.put("POSITION", "Senior Full-Stack Engineer");
        map.put("DEPARTMENT", "Engineering & Architecture");
        map.put("APPLICATION_TYPE", "Career Application");
        map.put("EXPERIENCE", "2-4 Years");
        map.put("LOCATION", "Remote (India)");
        map.put("PORTFOLIO_URL", "https://github.com/webliix-candidate");
        map.put("RESUME_LINK", "https://drive.google.com/file/d/sample-resume");
        map.put("PAYOUT_METHOD", "Direct Bank Transfer / UPI");
        map.put("PAYOUT_DETAILS", "aarav@oksbi");
        map.put("CLIENT_LEAD", "SME e-commerce storefront & SEO retainer introduction");
        map.put("INVOICE_NUMBER", "INV-2026-0042");
        map.put("ISSUE_DATE", "2026-10-15");
        map.put("AMOUNT", "₹48,500.00");
        map.put("PENDING_AMOUNT", "₹0.00");
        map.put("CURRENCY", "INR");
        map.put("STATUS", "ISSUED");
        map.put("DUE_DATE", "October 30, 2026");
        map.put("PAID_DATE", "October 11, 2026");
        map.put("PAYMENT_METHOD", "Bank Transfer");
        map.put("ITEMS_HTML", "<p style='color:#475569;font-size:13px;'>• Custom Web Platform Engineering — ₹48,500.00</p>");
        map.put("PHONE", "+91 98765 43210");
        map.put("SOURCE", "Website Contact Form");
        map.put("SERVICE", "Webliix LaunchKit");
        map.put("REQUIREMENTS", "Need a modern business website and SEO setup.");
        map.put("INQUIRY_DATE", "October 11, 2026");
        map.put("DATE", "October 11, 2026");
        map.put("EMPLOYEE_NAME", "Priya Verma");
        map.put("MONTH", "October");
        map.put("YEAR", "2026");
        map.put("GROSS_AMOUNT", "₹95,000.00");
        map.put("DEDUCTIONS", "₹10,000.00");
        map.put("NET_SALARY", "₹85,000.00");
        map.put("QUOTATION_NUMBER", "QT-2026-0089");
        map.put("TOTAL_AMOUNT", "₹1,25,000.00");
        map.put("VALID_DATE", "November 15, 2026");
        map.put("PROJECT_NAME", "Acme SaaS Platform");
        map.put("PROGRESS", "65%");
        map.put("TITLE", "System Delivery Milestone");
        map.put("SUBJECT", "Important Update from Webliix");
        map.put("MESSAGE", "Your requested system service tasks have been completed successfully.");
        map.put("TICKET_NUMBER", "TCK-2026-105");
        map.put("PRIORITY", "HIGH");
        map.put("STAFF_NAME", "Rohan Mehta");
        map.put("ASSIGNEE_NAME", "Rohan Mehta");
        map.put("ASSIGNED_BY", "System Admin");
        return map;
    }

    private EmailTemplateResponse toResponse(EmailTemplate t) {
        String category = EmailTemplateRenderer.normalizeCategory(t.getCategory());
        String senderEmail = (t.getSenderEmail() != null && !t.getSenderEmail().isBlank())
                ? t.getSenderEmail() : "noreply@webliix.com";
        String senderName = (t.getSenderName() != null && !t.getSenderName().isBlank())
                ? t.getSenderName()
                : (senderEmail.toLowerCase(Locale.ROOT).contains("support") ? "Webliix Support" : "Webliix Team");
        return EmailTemplateResponse.builder()
                .id(t.getId())
                .templateKey(t.getTemplateKey())
                .category(category)
                .subject(t.getSubject())
                .htmlContent(t.getHtmlContent())
                .headerHtml(t.getHeaderHtml() != null ? t.getHeaderHtml() : "")
                .footerHtml(t.getFooterHtml() != null ? t.getFooterHtml() : "")
                .effectiveHeaderHtml(emailTemplateRenderer.resolveEffectiveHeader(t))
                .effectiveFooterHtml(emailTemplateRenderer.resolveEffectiveFooter(t))
                .senderEmail(senderEmail)
                .senderName(senderName)
                .plainTextContent(t.getPlainTextContent())
                .isActive(t.getIsActive())
                .description(t.getDescription())
                .sampleVariables(t.getSampleVariables())
                .version(t.getVersion())
                .createdAt(t.getCreatedAt())
                .updatedAt(t.getUpdatedAt())
                .build();
    }
}
