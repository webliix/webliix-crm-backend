package com.webliix.notifications.service;

import com.webliix.notifications.strategy.MailSenderStrategy;
import com.webliix.settings.entity.SystemSetting;
import com.webliix.settings.service.SettingsCacheService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
@Slf4j
public class EmailServiceImpl implements EmailService {

    private final MailSenderStrategy mailSenderStrategy;
    private final SettingsCacheService settingsCacheService;
    private final EmailTemplateRenderer emailTemplateRenderer;

    @Value("${mail.automated.from:noreply@webliix.com}")
    private String automatedFromEmail;

    @Value("${mail.automated.from-name:Webliix Team}")
    private String automatedFromName;

    @Value("${mail.contact.from:contact@webliix.com}")
    private String contactFromEmail;

    @Value("${mail.contact.from-name:Webliix Team}")
    private String contactFromName;

    @Value("${mail.support.from:support@webliix.com}")
    private String supportFromEmail;

    @Value("${mail.support.from-name:Webliix Support}")
    private String supportFromName;

    public EmailServiceImpl(
            MailSenderStrategy mailSenderStrategy,
            SettingsCacheService settingsCacheService,
            EmailTemplateRenderer emailTemplateRenderer) {
        this.mailSenderStrategy = mailSenderStrategy;
        this.settingsCacheService = settingsCacheService;
        this.emailTemplateRenderer = emailTemplateRenderer;
    }

    @Async
    @Override
    public void sendTemplatedEmail(String templateKey, String to, Map<String, String> variables) {
        sendTemplatedEmail(templateKey, to, null, variables);
    }

    @Async
    @Override
    public void sendTemplatedEmail(String templateKey, String to, String subjectOverride, Map<String, String> variables) {
        if (to == null || to.isBlank()) {
            log.warn("Skipped sending templated email '{}' because recipient email is blank", templateKey);
            return;
        }
        EmailTemplateRenderer.RenderedEmail rendered =
                emailTemplateRenderer.render(templateKey, subjectOverride, variables);

        if (!rendered.active()) {
            log.info("Email template '{}' is inactive in Settings. Skipping dispatch to {}", templateKey, to);
            return;
        }

        if (!"MANUAL".equalsIgnoreCase(rendered.category()) && isGlobalEmailDisabled()) {
            log.info("Global email dispatch disabled in system settings. Suppressed '{}' email to {}", templateKey, to);
            return;
        }

        dispatchHtml(rendered.senderEmail(), rendered.senderName(), to.trim(), rendered.subject(), rendered.htmlBody());
    }

    @Async
    @Override
    public void sendWithSender(String senderEmail, String senderName, String to, String subject, String htmlBody) {
        String chosenFrom = (senderEmail != null && !senderEmail.isBlank()) ? senderEmail.trim() : automatedFromEmail;
        String chosenName = (senderName != null && !senderName.isBlank())
                ? senderName.trim()
                : (chosenFrom.toLowerCase().contains("support") ? supportFromName : automatedFromName);
        dispatchHtml(chosenFrom, chosenName, to, subject, htmlBody);
    }

    @Async
    @Override
    public void sendSupportHtmlEmail(String to, String subject, String htmlBody) {
        dispatchHtml(supportFromEmail, supportFromName, to, subject, htmlBody);
    }

    @Async
    @Override
    public void sendCustomHtmlEmail(String to, String subject, String htmlBody) {
        sendConversationalHtmlEmail(to, subject, htmlBody);
    }

    @Async
    @Override
    public void sendTemplateEmailWithSender(String to, String templateName, String subject, Map<String, String> variables, String senderEmail, String senderName) {
        EmailTemplateRenderer.RenderedEmail rendered =
                emailTemplateRenderer.render(templateName, subject, null, variables, senderEmail, senderName);
        if (!rendered.active()) {
            log.info("Email template '{}' is inactive in Settings. Skipping dispatch to {}", templateName, to);
            return;
        }
        dispatchHtml(rendered.senderEmail(), rendered.senderName(), to, rendered.subject(), rendered.htmlBody());
    }

    @Async
    @Override
    public void sendEmail(String to, String subject, String body) {
        sendConversationalEmail(to, subject, body);
    }

    @Async
    @Override
    public void sendHtmlEmail(String to, String subject, String htmlBody) {
        sendConversationalHtmlEmail(to, subject, htmlBody);
    }

    @Async
    @Override
    public void sendAutomatedHtmlEmail(String to, String subject, String htmlBody) {
        if (isGlobalEmailDisabled()) {
            log.info("Global email dispatch disabled in system settings. Suppressed email to: {}", to);
            return;
        }
        dispatchHtml(automatedFromEmail, automatedFromName, to, subject, htmlBody);
    }

    @Async
    @Override
    public void sendConversationalEmail(String to, String subject, String body) {
        try {
            boolean success = mailSenderStrategy.sendMail(
                    contactFromEmail,
                    contactFromName,
                    to,
                    subject,
                    body,
                    false
            );
            if (success) {
                log.info("Conversational text email sent to {} via {}", to, mailSenderStrategy.getProviderName());
            } else {
                log.error("Failed to send conversational text email to {}", to);
            }
        } catch (Exception e) {
            log.error("Exception during conversational text email dispatch to {}: {}", to, e.getMessage());
        }
    }

    private void sendConversationalHtmlEmail(String to, String subject, String htmlBody) {
        dispatchHtml(contactFromEmail, contactFromName, to, subject, htmlBody);
    }

    @Async
    @Override
    public void sendTemplateEmail(String to, String templateName, String subject) {
        sendTemplatedEmail(templateName, to, subject, Map.of());
    }

    @Async
    @Override
    public void sendNotificationEmail(String to, String title, String message) {
        Map<String, String> vars = Map.of(
                "TITLE", title != null ? title : "Webliix Notification",
                "SUBJECT", title != null ? title : "Webliix Notification",
                "MESSAGE", message != null ? message : ""
        );
        sendTemplatedEmail("system-notification", to, title, vars);
    }

    @Async
    @Override
    public void sendVerificationOtpEmail(String to, String name, String otp, int expirationMinutes) {
        try {
            mailSenderStrategy.unblockRecipient(to);
        } catch (Exception ex) {
            log.warn("Notice: unblockRecipient for {} had issue: {}", to, ex.getMessage());
        }
        Map<String, String> vars = Map.of(
                "NAME", name != null && !name.isBlank() ? name : "User",
                "EMAIL", to != null ? to : "",
                "OTP", otp != null ? otp : "",
                "EXPIRATION_MINUTES", String.valueOf(expirationMinutes)
        );
        sendTemplatedEmail("email-verification-otp", to, null, vars);
    }

    @Async
    @Override
    public void sendForgotPasswordOtpEmail(String to, String name, String otp, int expirationMinutes) {
        sendForgotPasswordOtpEmail(to, name, otp, expirationMinutes, "https://login.webliix.com");
    }

    @Async
    @Override
    public void sendForgotPasswordOtpEmail(String to, String name, String otp, int expirationMinutes, String resetUrl) {
        try {
            mailSenderStrategy.unblockRecipient(to);
        } catch (Exception ex) {
            log.warn("Notice: unblockRecipient for {} had issue: {}", to, ex.getMessage());
        }
        String effectiveUrl = (resetUrl != null && !resetUrl.isBlank()) ? resetUrl : "https://login.webliix.com";
        Map<String, String> vars = Map.of(
                "NAME", name != null && !name.isBlank() ? name : "User",
                "EMAIL", to != null ? to : "",
                "OTP", otp != null ? otp : "",
                "EXPIRATION_MINUTES", String.valueOf(expirationMinutes),
                "RESET_URL", effectiveUrl
        );
        sendTemplatedEmail("forgot-password-otp", to, null, vars);
    }

    @Async
    @Override
    public void sendPasswordResetSuccessEmail(String to, String name) {
        Map<String, String> vars = Map.of(
                "NAME", name != null && !name.isBlank() ? name : "User",
                "EMAIL", to != null ? to : "",
                "LOGIN_URL", "https://login.webliix.com"
        );
        sendTemplatedEmail("password-reset-success", to, null, vars);
    }

    private boolean isGlobalEmailDisabled() {
        try {
            SystemSetting globalSetting = settingsCacheService.getByKey("notify.global.email_enabled");
            return globalSetting != null && "false".equalsIgnoreCase(globalSetting.getSettingValue());
        } catch (Exception ex) {
            return false;
        }
    }

    private void dispatchHtml(String fromEmail, String fromName, String to, String subject, String htmlBody) {
        try {
            boolean success = mailSenderStrategy.sendMail(
                    fromEmail,
                    fromName,
                    to,
                    subject,
                    htmlBody,
                    true
            );
            if (success) {
                log.info("HTML email '{}' sent to {} from {} via {}", subject, to, fromEmail, mailSenderStrategy.getProviderName());
            } else {
                log.error("Failed to send HTML email '{}' to {} from {}", subject, to, fromEmail);
            }
        } catch (Exception e) {
            log.error("Exception during HTML email dispatch to {}: {}", to, e.getMessage());
        }
    }
}
