package com.webliix;

import com.webliix.audit.entity.AuditAction;
import com.webliix.audit.entity.AuditLog;
import com.webliix.audit.entity.AuditModule;
import com.webliix.audit.service.AuditService;
import com.webliix.crm.customer.dto.CreateCustomerRequest;
import com.webliix.crm.customer.dto.CustomerResponse;
import com.webliix.crm.customer.service.CustomerService;
import com.webliix.crm.lead.dto.PublicLeadRequest;
import com.webliix.crm.lead.repository.LeadRepository;
import com.webliix.crm.lead.service.LeadService;
import com.webliix.finance.dto.CreateInvoiceItemRequest;
import com.webliix.finance.dto.CreateInvoiceRequest;
import com.webliix.finance.dto.InvoiceTemplateConfigDto;
import com.webliix.finance.service.InvoiceService;
import com.webliix.finance.service.InvoiceTemplateService;
import com.webliix.finance.service.RevenueStatisticsService;
import com.webliix.notifications.dto.CreateNotificationRequest;
import com.webliix.notifications.enums.NotificationChannel;
import com.webliix.notifications.scheduler.InvoiceReminderScheduler;
import com.webliix.notifications.service.EmailTemplateRenderer;
import com.webliix.notifications.service.NotificationService;
import com.webliix.security.dto.UserProfileResponse;
import com.webliix.security.dto.UserSessionResponse;
import com.webliix.security.entity.Role;
import com.webliix.security.entity.User;
import com.webliix.security.entity.UserSession;
import com.webliix.security.repository.RoleRepository;
import com.webliix.security.repository.UserRepository;
import com.webliix.security.service.AuthService;
import com.webliix.security.service.UserSessionService;
import com.webliix.settings.dto.NotificationRuleItemDto;
import com.webliix.settings.dto.NotificationRulesConfigDto;
import com.webliix.settings.dto.SystemSettingRequest;
import com.webliix.settings.dto.SystemSettingResponse;
import com.webliix.settings.service.SystemSettingService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
public class PlatformFixesVerificationTest {

    @Autowired private SystemSettingService systemSettingService;
    @Autowired private InvoiceReminderScheduler invoiceReminderScheduler;
    @Autowired private AuditService auditService;
    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private UserSessionService userSessionService;
    @Autowired private CustomerService customerService;
    @Autowired private AuthService authService;
    @Autowired private NotificationService notificationService;
    @Autowired private FilterRegistrationBean<?> auditHttpFilterRegistration;
    @Autowired private LeadService leadService;
    @Autowired private LeadRepository leadRepository;
    @Autowired private InvoiceService invoiceService;
    @Autowired private InvoiceTemplateService invoiceTemplateService;
    @Autowired private RevenueStatisticsService revenueStatisticsService;

    @Test
    @DisplayName("General settings upsert supports editing and replacing existing keys cleanly")
    public void testGeneralSettingsUpsertAndReplace() {
        var req = new SystemSettingRequest();
        req.setSettingKey("app.name");
        req.setSettingValue("Webliix Custom Workspace");
        req.setSettingGroup("GENERAL");
        SystemSettingResponse saved = systemSettingService.upsertSetting(req);
        assertEquals("Webliix Custom Workspace", saved.getSettingValue());

        var req2 = new SystemSettingRequest();
        req2.setSettingKey("app.name");
        req2.setSettingValue("Webliix Replaced Name");
        req2.setSettingGroup("GENERAL");
        SystemSettingResponse replaced = systemSettingService.upsertSetting(req2);
        assertEquals(saved.getId(), replaced.getId());
        assertEquals("Webliix Replaced Name", replaced.getSettingValue());
    }

    @Test
    @DisplayName("Invoice reminder scheduler halts immediately when disabled in Notification Rules")
    public void testInvoiceReminderToggleEnforced() {
        NotificationRulesConfigDto config = systemSettingService.getNotificationConfig();
        config.setGlobalEmailEnabled(true);
        for (NotificationRuleItemDto rule : config.getRules()) {
            if ("invoice_due".equalsIgnoreCase(rule.getKey())) {
                rule.setEmailEnabled(false);
            }
        }
        systemSettingService.saveNotificationConfig(config);

        assertFalse(systemSettingService.isEmailDispatchRuleEnabled("invoice_due", "automation.invoice_reminders.enabled"));
        assertEquals(0, invoiceReminderScheduler.runInvoiceRemindersNow());
    }

    @Test
    @DisplayName("AuditHttpFilter outer Servlet registration is disabled and AuditService resolves full Account Name")
    public void testAuditFilterRegistrationAndAccountName() {
        assertFalse(auditHttpFilterRegistration.isEnabled(), "Outer Servlet filter registration must be disabled to preserve SecurityContext");

        Role adminRole = roleRepository.findByName("ADMIN")
                .orElseGet(() -> roleRepository.save(Role.builder().name("ADMIN").build()));
        User user = userRepository.save(User.builder()
                .firstName("Aarav")
                .lastName("Mehta")
                .email("aarav.audit@webliix.com")
                .password(passwordEncoder.encode("Test@1234"))
                .enabled(true)
                .emailVerified(true)
                .roles(Set.of(adminRole))
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build());

        AuditLog entry = auditService.recordForAccount(
                user.getId(),
                user.getEmail(),
                AuditAction.LOGIN,
                AuditModule.AUTH,
                "SESSION",
                "sess-1",
                null,
                "Logged in via CRM",
                "SUCCESS",
                new MockHttpServletRequest()
        );
        assertEquals("Aarav Mehta (aarav.audit@webliix.com)", entry.getUsername());
        assertNotEquals("anonymous", entry.getUsername());
    }

    @Test
    @DisplayName("UserSessionService tracks real device/browser/IP sessions and marks current session")
    public void testRealSessionTrackingAndRevocation() {
        User user = userRepository.save(User.builder()
                .firstName("Priya")
                .lastName("Kapoor")
                .email("priya.sess@webliix.com")
                .password(passwordEncoder.encode("Test@1234"))
                .enabled(true)
                .emailVerified(true)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build());

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/126.0.0.0 Safari/537.36");
        req.addHeader("X-Forwarded-For", "203.0.113.42");

        UserSession s1 = userSessionService.createSession(user, "CRM", req);
        UserSession s2 = userSessionService.createSession(user, "CLIENT", req);

        List<UserSessionResponse> active = userSessionService.getActiveSessions(user.getId(), s1.getSessionId());
        assertEquals(2, active.size());
        assertTrue(active.stream().anyMatch(s -> s.isCurrent() && "Google Chrome".equals(s.getBrowser())));

        int revoked = userSessionService.revokeOtherSessions(user.getId(), s1.getSessionId());
        assertEquals(1, revoked);
        assertFalse(userSessionService.isSessionActive(s2.getSessionId()));
        assertTrue(userSessionService.isSessionActive(s1.getSessionId()));
    }

    @Test
    @DisplayName("Customer CRM currency and timezone propagate cleanly to Client Portal user profile")
    public void testCustomerCurrencyAndTimezonePropagateToClientProfile() {
        CreateCustomerRequest req = new CreateCustomerRequest();
        req.setCompanyName("Dubai Horizon Trading LLC");
        req.setContactPerson("Tariq Al Mansoor");
        req.setEmail("tariq.horizon@example.com");
        req.setCountry("UAE");
        req.setPreferredCurrency("AED");
        req.setTimezone("Asia/Dubai");

        CustomerResponse created = customerService.createCustomer(req);
        assertEquals("AED", created.getPreferredCurrency());
        assertEquals("Asia/Dubai", created.getTimezone());

        UserProfileResponse profile = authService.getCurrentUser("tariq.horizon@example.com");
        assertEquals("AED", profile.getPreferredCurrency());
        assertEquals("Asia/Dubai", profile.getTimezone());
    }

    @Test
    @DisplayName("Direct message HTML helper preserves paragraphs and renders client-direct-message cleanly")
    public void testClientDirectMessageRendering() {
        String html = EmailTemplateRenderer.toEmailBodyHtml("Line one\nLine two");
        assertEquals("Line one<br/>Line two", html);
    }

    @Test
    @DisplayName("Unread notifications are scoped properly across staff/client portals including SENT alerts")
    public void testUnreadNotificationCountAcrossPortals() {
        notificationService.createNotification(CreateNotificationRequest.builder()
                .title("Test Unread Staff Alert")
                .message("Staff alert body")
                .recipient("ROLE_EMPLOYEE")
                .recipientType("EMPLOYEE")
                .channel(NotificationChannel.IN_APP)
                .referenceType("PROJECT")
                .build());

        var empAuth = new UsernamePasswordAuthenticationToken(
                "dev.staff@personal.org",
                null,
                List.of(new SimpleGrantedAuthority("ROLE_EMPLOYEE"), new SimpleGrantedAuthority("EMPLOYEE_PORTAL_ACCESS"))
        );
        var unread = notificationService.getUnreadNotificationsForUser(empAuth);
        assertTrue(unread.stream().anyMatch(n -> "Test Unread Staff Alert".equals(n.getTitle())));

        notificationService.markAllAsReadForUser(empAuth);
        var unreadAfter = notificationService.getUnreadNotificationsForUser(empAuth);
        assertFalse(unreadAfter.stream().anyMatch(n -> "Test Unread Staff Alert".equals(n.getTitle())));
    }

    @Test
    @DisplayName("Public lead stores full untruncated inquiry message and moves attribution into notes")
    public void testPublicLeadPreservesFullMessage() {
        String longMessage = "Hello Webliix team, ".repeat(25) + "End of detailed project requirements.";
        var req = PublicLeadRequest.builder()
                .name("Elena Rostova")
                .email("elena.rostova@example.com")
                .companyName("Rostova Studio")
                .phone("+1 415 555 0199")
                .serviceRequested("Custom Web App")
                .source("CONTACT_PAGE")
                .page("/contact")
                .requirements(longMessage)
                .build();

        var savedResp = leadService.createPublicLead(req);
        var entity = leadRepository.findById(savedResp.getLeadId()).orElseThrow();
        assertEquals(longMessage.trim(), entity.getRequirements());
        assertNotNull(entity.getNotes());
        assertTrue(entity.getNotes().contains("Custom Web App"));
    }

    @Test
    @DisplayName("EmailTemplateRenderer unifies width to 600px and strips legacy embedded headers and footers")
    public void testEmailLayoutSingleHeaderAndFooterUniformWidth() {
        String legacyDoc = """
            <!DOCTYPE html>
            <html><body>
            <table role="presentation" width="100%"><tr><td align="center">
            <table role="presentation" width="100%" style="max-width: 520px;">
                <!-- Header -->
                <tr><td><h1>Old Legacy Header</h1></td></tr>
                <tr><td><div class="body-content">Hello World</div></td></tr>
                <!-- Footer -->
                <tr><td><p>Old Legacy Footer</p></td></tr>
            </table>
            </td></tr></table>
            </body></html>
            """;

        String out = EmailTemplateRenderer.applyLayout(
                legacyDoc,
                "<div>New Brand Header</div>",
                "<div>New Brand Footer</div>"
        );
        assertFalse(out.contains("Old Legacy Header"));
        assertFalse(out.contains("Old Legacy Footer"));
        assertTrue(out.contains("New Brand Header"));
        assertTrue(out.contains("New Brand Footer"));
        assertTrue(out.contains("Hello World"));
        assertTrue(out.contains("max-width: 600px"));
    }

    @Test
    @DisplayName("USD invoices keep USD face value while CRM INR statistics convert to INR cleanly")
    public void testMultiCurrencyInvoiceAndConsolidatedInrReporting() {
        CreateCustomerRequest custReq = new CreateCustomerRequest();
        custReq.setCompanyName("Pacific Commerce Inc");
        custReq.setContactPerson("Liam Mercer");
        custReq.setEmail("liam.pacific@example.com");
        custReq.setCountry("United States");
        custReq.setPreferredCurrency("USD");
        custReq.setTimezone("America/New_York");
        CustomerResponse cust = customerService.createCustomer(custReq);

        var item = new CreateInvoiceItemRequest();
        item.setItemName("Enterprise Portal Setup");
        item.setQuantity(1);
        item.setUnitPrice(new java.math.BigDecimal("100.00"));

        var invReq = new CreateInvoiceRequest();
        invReq.setCustomerId(cust.getId());
        invReq.setCurrency("USD");
        invReq.setItems(List.of(item));

        var created = invoiceService.createInvoice(invReq);
        assertEquals("USD", created.getCurrency());
        assertEquals(0, new java.math.BigDecimal("100.00").compareTo(created.getTotalAmount()));
        assertNotNull(created.getExchangeRateToInr());
        assertTrue(created.getExchangeRateToInr().compareTo(new java.math.BigDecimal("10")) > 0);
        assertTrue(created.getInrTotalAmount().compareTo(new java.math.BigDecimal("1000")) > 0);

        var rev = revenueStatisticsService.getRevenueStatistics();
        assertTrue(rev.getTotalRevenue().compareTo(new java.math.BigDecimal("1000")) > 0);

        // Partial currency/rate update must preserve line items & totals
        var updatedCur = invoiceService.updateInvoiceCurrency(created.getId(), "EUR", new java.math.BigDecimal("95.00"));
        assertEquals("EUR", updatedCur.getCurrency());
        assertEquals(0, new java.math.BigDecimal("100.00").compareTo(updatedCur.getTotalAmount()));
        assertEquals(0, new java.math.BigDecimal("95.000000").compareTo(updatedCur.getExchangeRateToInr()));
        assertEquals(0, new java.math.BigDecimal("9500.00").compareTo(updatedCur.getInrTotalAmount()));
        assertNotNull(updatedCur.getItems());
        assertEquals(1, updatedCur.getItems().size());
    }

    @Test
    @DisplayName("Invoice document template settings save and reset cleanly")
    public void testInvoiceDocumentTemplatePersistence() {
        InvoiceTemplateConfigDto cfg = invoiceTemplateService.getTemplateConfig();
        assertNotNull(cfg.getCompanyName());
        cfg.setSignatoryName("Custom Finance Director");
        InvoiceTemplateConfigDto saved = invoiceTemplateService.updateTemplateConfig(cfg);
        assertEquals("Custom Finance Director", saved.getSignatoryName());

        InvoiceTemplateConfigDto reset = invoiceTemplateService.resetTemplateConfig();
        assertTrue(reset.getSignatoryName().contains("Webliix Hub"));
    }
}
