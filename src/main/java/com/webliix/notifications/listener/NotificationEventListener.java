package com.webliix.notifications.listener;

import com.webliix.notifications.dto.CreateNotificationRequest;
import com.webliix.notifications.enums.NotificationChannel;
import com.webliix.notifications.enums.ReferenceType;
import com.webliix.notifications.event.*;
import com.webliix.notifications.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class NotificationEventListener {

    private final NotificationService notificationService;
    private final com.webliix.notifications.service.EmailService emailService;

    @EventListener
    public void onLeadCreated(LeadCreatedEvent event) {
        CreateNotificationRequest request = CreateNotificationRequest.builder()
                .title("New Inbound Lead")
                .message("A new CRM lead '" + event.getLeadName() + "' has been captured.")
                .recipient("ROLE_ADMIN")
                .recipientType("ADMIN")
                .channel(NotificationChannel.IN_APP)
                .referenceType(ReferenceType.LEAD.name())
                .referenceId(event.getLeadId())
                .build();
        notificationService.createNotification(request);
    }

    @EventListener
    public void onTicketAssigned(TicketAssignedEvent event) {
        CreateNotificationRequest request = CreateNotificationRequest.builder()
                .title("Ticket Assigned")
                .message("Ticket #" + event.getTicketNumber() + " has been assigned to you.")
                .recipient(event.getEmployeeEmail())
                .recipientType("EMPLOYEE")
                .channel(NotificationChannel.EMAIL)
                .referenceType(ReferenceType.TICKET.name())
                .referenceId(event.getTicketId())
                .build();
        notificationService.createNotification(request);
    }

    @EventListener
    public void onInvoicePaid(InvoicePaidEvent event) {
        CreateNotificationRequest request = CreateNotificationRequest.builder()
                .title("Invoice Paid")
                .message("Invoice #" + event.getInvoiceNumber() + " for amount " + event.getAmount() + " has been paid.")
                .recipient(event.getCustomerEmail())
                .recipientType("CUSTOMER")
                .channel(NotificationChannel.EMAIL)
                .referenceType(ReferenceType.INVOICE.name())
                .referenceId(event.getInvoiceId())
                .build();
        notificationService.createNotification(request);
    }

    @EventListener
    public void onPayrollGenerated(PayrollGeneratedEvent event) {
        CreateNotificationRequest request = CreateNotificationRequest.builder()
                .title("Payroll Generated")
                .message("Your payroll has been generated for amount " + event.getAmount())
                .recipient(event.getEmployeeEmail())
                .recipientType("EMPLOYEE")
                .channel(NotificationChannel.EMAIL)
                .referenceType(ReferenceType.PAYROLL.name())
                .referenceId(event.getPayrollId())
                .build();
        notificationService.createNotification(request);
    }

    @EventListener
    public void onProjectCreated(ProjectCreatedEvent event) {
        CreateNotificationRequest request = CreateNotificationRequest.builder()
                .title("New Project Created: " + event.getProjectName())
                .message("Project '" + event.getProjectName() + "' has been created for you. You can track progress and milestones in your Client Portal.")
                .recipient(event.getCustomerEmail())
                .recipientType("CUSTOMER")
                .channel(NotificationChannel.IN_APP)
                .referenceType(ReferenceType.PROJECT.name())
                .referenceId(event.getProjectId())
                .build();
        notificationService.createNotification(request);

        if (event.getCustomerEmail() != null && !event.getCustomerEmail().isEmpty()) {
            java.util.Map<String, String> vars = new java.util.HashMap<>();
            vars.put("CLIENT_NAME", "Valued Client");
            vars.put("PROJECT_NAME", event.getProjectName() != null ? event.getProjectName() : "Your Project");
            vars.put("TITLE", "Project Initiated: " + (event.getProjectName() != null ? event.getProjectName() : ""));
            vars.put("MESSAGE", "Standard phases and milestones have been configured. Track live progress in the Webliix Client Portal.");
            vars.put("PORTAL_URL", "https://login.webliix.com");
            emailService.sendTemplatedEmail("project-created", event.getCustomerEmail(), vars);
        }
    }

    @EventListener
    public void onProjectUpdate(ProjectUpdateEvent event) {
        CreateNotificationRequest request = CreateNotificationRequest.builder()
                .title(event.getTitle() != null ? event.getTitle() : "Project Update: " + event.getProjectName())
                .message(event.getMessage() != null ? event.getMessage() : "Project '" + event.getProjectName() + "' has been updated.")
                .recipient(event.getCustomerEmail())
                .recipientType("CUSTOMER")
                .channel(NotificationChannel.IN_APP)
                .referenceType(ReferenceType.PROJECT.name())
                .referenceId(event.getProjectId())
                .build();
        notificationService.createNotification(request);

        if (event.getCustomerEmail() != null && !event.getCustomerEmail().isEmpty()) {
            java.util.Map<String, String> vars = new java.util.HashMap<>();
            vars.put("CLIENT_NAME", "Valued Client");
            vars.put("PROJECT_NAME", event.getProjectName() != null ? event.getProjectName() : "Project");
            vars.put("TITLE", event.getTitle() != null ? event.getTitle() : event.getProjectName());
            vars.put("MESSAGE", event.getMessage() != null ? event.getMessage() : "Project milestone/status has been updated.");
            vars.put("PROGRESS", event.getProgressPercentage() != null ? event.getProgressPercentage() + "%" : "Updated");
            vars.put("STATUS", event.getStatus() != null ? event.getStatus() : (event.getProgressPercentage() != null ? "Progress " + event.getProgressPercentage() + "%" : "Updated"));
            vars.put("PORTAL_URL", "https://login.webliix.com");
            emailService.sendTemplatedEmail("project-status-updated", event.getCustomerEmail(), vars);
        }
    }
}
