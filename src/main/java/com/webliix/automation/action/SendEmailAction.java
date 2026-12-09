package com.webliix.automation.action;

import com.webliix.notifications.service.EmailService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

@Component("SEND_EMAIL")
public class SendEmailAction implements AutomationAction {

    private static final Logger logger = LoggerFactory.getLogger(SendEmailAction.class);
    private final EmailService emailService;

    public SendEmailAction(EmailService emailService) {
        this.emailService = emailService;
    }

    @Override
    public void execute(Map<String, Object> context, Map<String, Object> parameters) {
        String recipient = parameters.get("recipient") != null ? String.valueOf(parameters.get("recipient")) : null;
        String subject = parameters.get("subject") != null ? String.valueOf(parameters.get("subject")) : null;
        String template = parameters.get("template") != null ? String.valueOf(parameters.get("template")) : null;
        String body = parameters.get("body") != null ? String.valueOf(parameters.get("body")) : "";

        if (recipient == null || recipient.isBlank()) {
            logger.warn("SEND_EMAIL action skipped due to missing recipient");
            return;
        }

        Map<String, String> vars = new HashMap<>();
        if (context != null) {
            context.forEach((k, v) -> {
                if (k != null && v != null) vars.put(k, String.valueOf(v));
            });
        }
        parameters.forEach((k, v) -> {
            if (k != null && v != null) vars.put(k, String.valueOf(v));
        });
        if (subject != null && !subject.isBlank()) {
            vars.putIfAbsent("TITLE", subject);
            vars.putIfAbsent("SUBJECT", subject);
        }
        if (!body.isBlank()) {
            vars.putIfAbsent("MESSAGE", body);
        }

        String resolvedTemplate = (template != null && !template.isBlank() && !"null".equalsIgnoreCase(template))
                ? template.trim()
                : "system-notification";

        emailService.sendTemplatedEmail(resolvedTemplate, recipient.trim(), subject, vars);
        logger.info("Automation SEND_EMAIL executed using template '{}' for recipient={}", resolvedTemplate, recipient);
    }
}
