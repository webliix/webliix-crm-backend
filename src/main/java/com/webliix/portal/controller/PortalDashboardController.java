package com.webliix.portal.controller;

import com.webliix.crm.customer.repository.CustomerRepository;
import com.webliix.finance.enums.InvoiceStatus;
import com.webliix.finance.repository.InvoiceRepository;
import com.webliix.notifications.service.NotificationService;
import com.webliix.projects.repository.ProjectRepository;
import com.webliix.security.annotation.RequirePermission;
import com.webliix.tickets.enums.TicketStatus;
import com.webliix.tickets.repository.TicketRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/portal/dashboard")
@RequiredArgsConstructor
@RequirePermission("CLIENT_PORTAL_ACCESS")
public class PortalDashboardController {

    private final ProjectRepository projectRepository;
    private final InvoiceRepository invoiceRepository;
    private final TicketRepository ticketRepository;
    private final NotificationService notificationService;
    private final CustomerRepository customerRepository;

    @GetMapping
    public ResponseEntity<Map<String, Object>> dashboard(Authentication authentication) {
        String email = authentication != null && authentication.getName() != null
                ? authentication.getName().trim().toLowerCase()
                : "";

        var customerOpt = !email.isBlank()
                ? customerRepository.findByEmail(email).or(() -> customerRepository.findByEmail(authentication.getName()))
                : java.util.Optional.<com.webliix.crm.customer.entity.Customer>empty();

        long totalProjects = !email.isBlank()
                ? projectRepository.findByCustomerEmail(email, PageRequest.of(0, 1)).getTotalElements()
                : 0L;
        long pendingInvoices = !email.isBlank()
                ? invoiceRepository.findByCustomerEmail(email, PageRequest.of(0, 500)).getContent().stream()
                    .filter(i -> i.getStatus() != InvoiceStatus.PAID)
                    .count()
                : 0L;
        long openTickets = customerOpt
                .map(c -> ticketRepository.findByCustomerIdOrderByCreatedAtDesc(c.getId()).stream()
                        .filter(t -> t.getStatus() == TicketStatus.OPEN || t.getStatus() == TicketStatus.IN_PROGRESS)
                        .count())
                .orElse(0L);
        long unreadNotifications = authentication == null
                ? 0
                : notificationService.getUnreadNotificationsForUser(authentication).size();

        Map<String, Object> payload = new HashMap<>();
        payload.put("activeProjects", totalProjects);
        payload.put("pendingInvoices", pendingInvoices);
        payload.put("openTickets", openTickets);
        payload.put("unreadNotifications", unreadNotifications);

        return ResponseEntity.ok(payload);
    }
}

