package com.webliix.crm.lead.listener;

import com.webliix.crm.lead.event.PublicLeadSubmittedEvent;
import com.webliix.notifications.dto.CreateNotificationRequest;
import com.webliix.notifications.enums.NotificationChannel;
import com.webliix.notifications.enums.ReferenceType;
import com.webliix.notifications.service.EmailService;
import com.webliix.notifications.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class PublicLeadEventListener {

    private final EmailService emailService;
    private final NotificationService notificationService;

    @Async
    @EventListener
    public void handlePublicLeadSubmitted(PublicLeadSubmittedEvent event) {
        log.info("Processing PublicLeadSubmittedEvent for lead ID: {}, Email: {}", event.getLeadId(), event.getEmail());

        // 1. Dispatch Automated Inquiry Confirmation Email (skip if Veytable already dispatched its dedicated template)
        boolean isVeytableLead = event.getSource() != null && event.getSource().toLowerCase().contains("veytable");
        if (!isVeytableLead) {
            try {
                String name = event.getContactPerson() != null && !event.getContactPerson().isBlank() ? event.getContactPerson() : "Valued Customer";
                String service = event.getServiceRequested() != null && !event.getServiceRequested().isBlank() ? event.getServiceRequested() : "General Consultation";
                String company = event.getCompanyName() != null && !event.getCompanyName().isBlank() ? event.getCompanyName() : "Individual / Startup";
                String rawRequirements = event.getRequirements() != null && !event.getRequirements().isBlank() ? event.getRequirements() : "N/A";
                String formattedRequirements = com.webliix.notifications.service.EmailTemplateRenderer.toEmailBodyHtml(rawRequirements);

                java.util.Map<String, String> vars = new java.util.HashMap<>();
                vars.put("NAME", name);
                vars.put("SERVICE", service);
                vars.put("COMPANY", company);
                vars.put("REQUIREMENTS", formattedRequirements);
                vars.put("MESSAGE", formattedRequirements);
                vars.put("INQUIRY_DATE", java.time.LocalDate.now().toString());

                emailService.sendTemplatedEmail("lead-inquiry-acknowledgment", event.getEmail(), vars);
                log.info("Automated lead inquiry acknowledgment email queued for {}", event.getEmail());
            } catch (Exception ex) {
                log.error("Failed to send automated lead welcome email to {}: {}", event.getEmail(), ex.getMessage());
            }
        }

        // 2. Dispatch Internal CRM Notification for Sales / Admin Team
        try {
            String leadTitle = (event.getServiceRequested() != null ? event.getServiceRequested() : "Public Lead")
                    + " Inquiry - " + event.getContactPerson();

            String fullReqText = (event.getRequirements() != null && !event.getRequirements().isBlank())
                    ? event.getRequirements().trim()
                    : "No detailed notes provided";
            String notifMessage = "New lead from website (" + (event.getServiceRequested() != null ? event.getServiceRequested() : "General") + ") — "
                    + "Email: " + event.getEmail()
                    + (event.getPhone() != null && !event.getPhone().isBlank() ? ", Phone: " + event.getPhone() : "")
                    + "\nMessage: " + fullReqText;

            CreateNotificationRequest notifRequest = CreateNotificationRequest.builder()
                    .title(leadTitle)
                    .message(notifMessage)
                    .recipient("ROLE_ADMIN")
                    .recipientType("ADMIN")
                    .channel(NotificationChannel.IN_APP)
                    .referenceType(ReferenceType.LEAD.name())
                    .referenceId(event.getLeadId())
                    .build();

            notificationService.createNotification(notifRequest);
            log.info("Internal CRM notification created for Lead ID {} targeted strictly to ROLE_ADMIN", event.getLeadId());
        } catch (Exception ex) {
            log.error("Failed to create internal CRM notification for Lead ID {}: {}", event.getLeadId(), ex.getMessage());
        }
    }
}
