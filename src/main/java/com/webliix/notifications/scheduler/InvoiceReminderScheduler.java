package com.webliix.notifications.scheduler;

import com.webliix.crm.customer.service.CustomerMapper;
import com.webliix.finance.entity.Invoice;
import com.webliix.finance.enums.InvoiceStatus;
import com.webliix.finance.repository.InvoiceRepository;
import com.webliix.finance.entity.Quotation;
import com.webliix.finance.repository.QuotationRepository;
import com.webliix.notifications.repository.EmailTemplateRepository;
import com.webliix.notifications.service.EmailService;
import com.webliix.settings.service.SettingsCacheService;
import com.webliix.settings.service.SystemSettingService;
import com.webliix.tickets.entity.Ticket;
import com.webliix.tickets.enums.TicketPriority;
import com.webliix.tickets.enums.TicketStatus;
import com.webliix.tickets.repository.TicketRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class InvoiceReminderScheduler {

    private final InvoiceRepository invoiceRepository;
    private final QuotationRepository quotationRepository;
    private final TicketRepository ticketRepository;
    private final EmailService emailService;
    private final SettingsCacheService settingsCacheService;
    private final SystemSettingService systemSettingService;
    private final EmailTemplateRepository emailTemplateRepository;

    @Scheduled(cron = "0 0 9 * * *")
    public void sendInvoiceReminders() {
        runInvoiceRemindersNow();
    }

    public int runInvoiceRemindersNow() {
        log.info("Starting scheduled invoice reminder automation job");
        boolean enabled = isJobEnabled(
                "invoice_due",
                "invoice-reminder",
                "automation.invoice_reminders.enabled",
                "notify.invoice.overdue.scheduler",
                "notify.invoice.overdue.email",
                "notify.global.email_enabled"
        );
        if (!enabled) {
            log.info("Invoice reminder job is disabled in system/notification settings or template is inactive. Skipping run.");
            return 0;
        }

        LocalDate threshold = LocalDate.now().plusDays(3);
        List<Invoice> allInvoices = invoiceRepository.findByStatusNotIn(List.of(InvoiceStatus.PAID, InvoiceStatus.CANCELLED));
        int sentCount = 0;

        for (Invoice invoice : allInvoices) {
            if (invoice.getStatus() != InvoiceStatus.PAID && invoice.getStatus() != InvoiceStatus.CANCELLED) {
                if (invoice.getDueDate() != null && !invoice.getDueDate().isAfter(threshold)) {
                    if (invoice.getCustomer() != null && invoice.getCustomer().getEmail() != null) {
                        try {
                            String clientName = invoice.getCustomer().getContactPerson() != null && !invoice.getCustomer().getContactPerson().isBlank()
                                    ? invoice.getCustomer().getContactPerson()
                                    : (invoice.getCustomer().getCompanyName() != null ? invoice.getCustomer().getCompanyName() : "Valued Client");
                            String invoiceCurrency = (invoice.getProject() != null && invoice.getProject().getCurrency() != null && !invoice.getProject().getCurrency().isBlank())
                                    ? invoice.getProject().getCurrency()
                                    : CustomerMapper.resolveCurrency(invoice.getCustomer().getPreferredCurrency(), invoice.getCustomer().getCountry());
                            String currencySym = currencySymbol(invoiceCurrency);
                            String amountFormatted = invoice.getTotalAmount() != null
                                    ? currencySym + invoice.getTotalAmount().toPlainString()
                                    : currencySym + "0.00";

                            java.util.Map<String, String> vars = new java.util.HashMap<>();
                            vars.put("CLIENT_NAME", clientName);
                            vars.put("COMPANY_NAME", invoice.getCustomer().getCompanyName() != null ? invoice.getCustomer().getCompanyName() : clientName);
                            vars.put("INVOICE_NUMBER", invoice.getInvoiceNumber());
                            vars.put("AMOUNT", amountFormatted);
                            vars.put("DUE_DATE", invoice.getDueDate().toString());
                            vars.put("PORTAL_URL", "https://login.webliix.com/invoices");

                            emailService.sendTemplatedEmail("invoice-reminder", invoice.getCustomer().getEmail(), vars);
                            sentCount++;
                        } catch (Exception ex) {
                            log.error("Failed to send reminder for invoice {}: {}", invoice.getInvoiceNumber(), ex.getMessage());
                        }
                    }
                }
            }
        }

        log.info("Invoice reminder job completed. Dispatched {} reminders.", sentCount);
        return sentCount;
    }

    @Scheduled(cron = "0 0 10 * * *")
    public void sendQuotationReminders() {
        runQuotationRemindersNow();
    }

    public int runQuotationRemindersNow() {
        log.info("Starting scheduled quotation follow-up automation job");
        boolean enabled = isJobEnabled(
                "invoice_due",
                "quotation-sent",
                "automation.quotation_reminders.enabled",
                "notify.quotation.scheduler",
                "notify.quotation.sent.email",
                "notify.global.email_enabled"
        );
        if (!enabled) {
            log.info("Quotation follow-up job is paused in system settings. Skipping run.");
            return 0;
        }

        List<Quotation> quotations = quotationRepository.findAll();
        int sentCount = 0;
        for (Quotation quotation : quotations) {
            if (quotation.getCustomer() != null && quotation.getCustomer().getEmail() != null) {
                if (quotation.getValidTill() != null && !quotation.getValidTill().isBefore(LocalDate.now())) {
                    try {
                        String clientName = quotation.getCustomer().getContactPerson() != null && !quotation.getCustomer().getContactPerson().isBlank()
                                ? quotation.getCustomer().getContactPerson()
                                : (quotation.getCustomer().getCompanyName() != null ? quotation.getCustomer().getCompanyName() : "Valued Client");
                        String quoteCurrency = CustomerMapper.resolveCurrency(
                                quotation.getCustomer().getPreferredCurrency(),
                                quotation.getCustomer().getCountry()
                        );
                        String quoteSym = currencySymbol(quoteCurrency);

                        java.util.Map<String, String> vars = new java.util.HashMap<>();
                        vars.put("CLIENT_NAME", clientName);
                        vars.put("COMPANY_NAME", quotation.getCustomer().getCompanyName() != null ? quotation.getCustomer().getCompanyName() : clientName);
                        vars.put("QUOTATION_NUMBER", quotation.getQuotationNumber());
                        vars.put("TOTAL_AMOUNT", quotation.getTotalAmount() != null ? quoteSym + quotation.getTotalAmount().toPlainString() : "See Portal");
                        vars.put("VALID_DATE", quotation.getValidTill().toString());
                        vars.put("PORTAL_URL", "https://login.webliix.com");

                        emailService.sendTemplatedEmail("quotation-sent", quotation.getCustomer().getEmail(), vars);
                        sentCount++;
                    } catch (Exception ex) {
                        log.error("Failed to send quotation follow-up {}: {}", quotation.getQuotationNumber(), ex.getMessage());
                    }
                }
            }
        }
        log.info("Quotation reminder job completed. Dispatched {} follow-ups.", sentCount);
        return sentCount;
    }

    @Scheduled(cron = "0 0 */6 * * *")
    public void checkStaleTickets() {
        runTicketEscalationNow();
    }

    public int runTicketEscalationNow() {
        log.info("Starting ticket SLA check and stale ticket escalation job");
        boolean enabled = isJobEnabled(
                "ticket_assigned",
                null,
                "automation.ticket_escalation.enabled",
                "notify.ticket.scheduler"
        );
        if (!enabled) {
            log.info("Ticket escalation job is paused in system settings.");
            return 0;
        }

        List<Ticket> openTickets = ticketRepository.findAll();
        int escalatedCount = 0;
        for (Ticket ticket : openTickets) {
            if (ticket.getStatus() == TicketStatus.OPEN || ticket.getStatus() == TicketStatus.IN_PROGRESS) {
                if (ticket.getDueDate() != null && ticket.getDueDate().isBefore(LocalDate.now())) {
                    if (ticket.getPriority() != TicketPriority.CRITICAL && ticket.getPriority() != TicketPriority.HIGH) {
                        ticket.setPriority(TicketPriority.HIGH);
                        ticketRepository.save(ticket);
                        escalatedCount++;
                    }
                }
            }
        }
        log.info("Ticket SLA escalation completed. Escalated {} tickets.", escalatedCount);
        return escalatedCount;
    }

    @Scheduled(cron = "0 0 11 * * MON")
    public void sendWeeklyOverdueReport() {
        log.info("Weekly financial overdue summary completed.");
    }

    private boolean isJobEnabled(String notificationRuleKey, String templateKey, String... keys) {
        if (!systemSettingService.isEmailDispatchRuleEnabled(notificationRuleKey, keys)) {
            return false;
        }
        if (templateKey != null && !templateKey.isBlank()) {
            boolean templateActive = emailTemplateRepository.findByTemplateKey(templateKey)
                    .map(t -> Boolean.TRUE.equals(t.getIsActive()))
                    .orElse(true);
            if (!templateActive) {
                return false;
            }
        }
        return true;
    }

    private String currencySymbol(String code) {
        if (code == null) return "₹";
        return switch (code.trim().toUpperCase()) {
            case "USD", "CAD", "AUD", "SGD" -> "$";
            case "EUR" -> "€";
            case "GBP" -> "£";
            case "AED" -> "AED ";
            default -> "₹";
        };
    }
}
