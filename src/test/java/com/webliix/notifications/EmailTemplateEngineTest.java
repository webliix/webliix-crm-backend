package com.webliix.notifications;

import com.webliix.notifications.dto.CreateEmailTemplateRequest;
import com.webliix.notifications.dto.EmailTemplateResponse;
import com.webliix.notifications.dto.GlobalEmailLayoutDto;
import com.webliix.notifications.service.EmailTemplateRenderer;
import com.webliix.notifications.service.EmailTemplateService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
public class EmailTemplateEngineTest {

    @Autowired
    private EmailTemplateService emailTemplateService;

    @Autowired
    private EmailTemplateRenderer emailTemplateRenderer;

    @Test
    @DisplayName("Verify V70 migration script exists and adds category and sender_name columns safely")
    public void testV70MigrationExists() throws Exception {
        ClassPathResource resource = new ClassPathResource("db/migration/V70__add_email_template_category_and_layouts.sql");
        assertTrue(resource.exists(), "V70 migration must exist");
        try (InputStream is = resource.getInputStream()) {
            String sql = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(sql.contains("ADD COLUMN IF NOT EXISTS category"));
            assertTrue(sql.contains("ADD COLUMN IF NOT EXISTS sender_name"));
        }
    }

    @Test
    @DisplayName("Verify all seeded templates are categorized and include all core triggers")
    public void testSeededCategories() {
        List<EmailTemplateResponse> all = emailTemplateService.getAllTemplates();
        assertTrue(all.size() >= 25, "All system templates should be seeded");

        assertEquals("SUPPORT", findByKey(all, "veytable-lead-thank-you").getCategory());
        assertEquals("MANUAL", findByKey(all, "lead-direct-message").getCategory());
        assertEquals("MANUAL", findByKey(all, "newsletter-broadcast").getCategory());
        assertEquals("NOTIFICATION", findByKey(all, "payroll-generated").getCategory());
        assertEquals("AUTOMATED", findByKey(all, "invoice-generated").getCategory());
        assertEquals("AUTOMATED", findByKey(all, "project-created").getCategory());
    }

    @Test
    @DisplayName("Verify 3-tier header/footer cascade (Template Override -> Category Layout -> Global Layout) and token substitution")
    public void testCategoryLayoutCascadeAndRendering() {
        emailTemplateService.updateGlobalLayout(GlobalEmailLayoutDto.builder()
                .headerHtml("<!-- GLOBAL HDR -->")
                .footerHtml("<!-- GLOBAL FTR -->")
                .build());

        emailTemplateService.updateCategoryLayout("SUPPORT", GlobalEmailLayoutDto.builder()
                .headerHtml("<!-- SUPPORT HDR -->")
                .footerHtml("<!-- SUPPORT FTR -->")
                .build());

        EmailTemplateResponse created = emailTemplateService.createTemplate(CreateEmailTemplateRequest.builder()
                .templateKey("custom-support-check-" + System.currentTimeMillis())
                .category("SUPPORT")
                .subject("Ticket {{TICKET_NUMBER}} Update")
                .htmlContent("<html><body><p>Dear [CUSTOMER_NAME]{{CLIENT_NAME}}, Invoice {{INVOICE_NUMBER}}</p></body></html>")
                .senderEmail("support@webliix.com")
                .senderName("Webliix Helpdesk")
                .build());

        EmailTemplateRenderer.RenderedEmail rendered = emailTemplateRenderer.render(
                created.getTemplateKey(),
                null,
                Map.of(
                        "CLIENT_NAME", "Acme Corp",
                        "TICKET_NUMBER", "TCK-101",
                        "INVOICE_NUMBER", "INV-900"
                )
        );

        assertEquals("Ticket TCK-101 Update", rendered.subject());
        assertEquals("support@webliix.com", rendered.senderEmail());
        assertEquals("Webliix Helpdesk", rendered.senderName());
        assertTrue(rendered.htmlBody().contains("<!-- SUPPORT HDR -->"), "Should inherit SUPPORT category header");
        assertTrue(rendered.htmlBody().contains("<!-- SUPPORT FTR -->"), "Should inherit SUPPORT category footer");
        assertTrue(rendered.htmlBody().contains("Dear Acme Corp, Invoice INV-900"), "Should deduplicate legacy [TOKEN]{{TOKEN}}");
        assertFalse(rendered.htmlBody().contains("[CUSTOMER_NAME]"));
    }

    private EmailTemplateResponse findByKey(List<EmailTemplateResponse> list, String key) {
        return list.stream()
                .filter(t -> key.equals(t.getTemplateKey()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing seeded template: " + key));
    }
}
