package com.webliix.notifications.service;

import com.webliix.notifications.dto.GlobalEmailLayoutDto;
import com.webliix.notifications.entity.EmailTemplate;
import com.webliix.notifications.repository.EmailTemplateRepository;
import com.webliix.settings.entity.SystemSetting;
import com.webliix.settings.service.SettingsCacheService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;

/**
 * Single authoritative renderer for all emails across CRM, Portals, Auth, Finance, HR, and Support.
 * Resolves templates from PostgreSQL (email_templates), cascades headers & footers
 * (Template Override -> Category Layout -> Global Layout), and substitutes variables cleanly.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class EmailTemplateRenderer {

    public static final List<String> CATEGORIES = List.of("AUTOMATED", "SUPPORT", "MANUAL", "NOTIFICATION");

    public static final String DEFAULT_GLOBAL_HEADER = """
        <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="background-color: #0f172a; padding: 22px 30px; text-align: center; border-radius: 8px 8px 0 0;">
            <tr>
                <td align="center">
                    <img src="https://res.cloudinary.com/vhth8clt/image/upload/v1788210409/logo.png" alt="Webliix" style="height: 38px; max-width: 170px; object-fit: contain; display: block; margin: 0 auto;" />
                </td>
            </tr>
        </table>
        """;

    public static final String DEFAULT_GLOBAL_FOOTER = """
        <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="background-color: #f8fafc; padding: 22px 30px; border-top: 1px solid #e2e8f0; text-align: center; border-radius: 0 0 8px 8px;">
            <tr>
                <td>
                    <p style="margin: 0 0 5px 0; color: #334155; font-size: 13px; font-weight: 700;">Webliix Hub • Enterprise Client & Management Platform</p>
                    <p style="margin: 0 0 6px 0; color: #94a3b8; font-size: 11px;">B-34, Galaxy Blue Sapphire Plaza, Sector 4, Greater Noida West, UP 201305</p>
                    <p style="margin: 0; color: #64748b; font-size: 11px;">Inquiries: contact@webliix.com | Support: support@webliix.com | webliix.com</p>
                </td>
            </tr>
        </table>
        """;

    private final EmailTemplateRepository emailTemplateRepository;
    private final SettingsCacheService settingsCacheService;

    public record RenderedEmail(
            String templateKey,
            String category,
            String subject,
            String htmlBody,
            String plainTextBody,
            String senderEmail,
            String senderName,
            boolean active
    ) {}

    public static String normalizeCategory(String category) {
        if (category == null || category.isBlank()) return "AUTOMATED";
        String upper = category.trim().toUpperCase(Locale.ROOT);
        return CATEGORIES.contains(upper) ? upper : "AUTOMATED";
    }

    public GlobalEmailLayoutDto getGlobalLayout() {
        String header = readSetting("email.global.header_html");
        String footer = readSetting("email.global.footer_html");
        return GlobalEmailLayoutDto.builder()
                .headerHtml(isNonBlank(header) ? header : DEFAULT_GLOBAL_HEADER)
                .footerHtml(isNonBlank(footer) ? footer : DEFAULT_GLOBAL_FOOTER)
                .build();
    }

    /**
     * Returns raw category-specific layout overrides (empty string when inheriting Global Layout).
     */
    public GlobalEmailLayoutDto getCategoryLayoutOverride(String category) {
        String norm = normalizeCategory(category);
        String header = readSetting("email.category." + norm + ".header_html");
        String footer = readSetting("email.category." + norm + ".footer_html");
        return GlobalEmailLayoutDto.builder()
                .headerHtml(header != null ? header : "")
                .footerHtml(footer != null ? footer : "")
                .build();
    }

    public String resolveEffectiveHeader(EmailTemplate template) {
        if (template != null && isNonBlank(template.getHeaderHtml())) {
            return template.getHeaderHtml();
        }
        String category = template != null ? normalizeCategory(template.getCategory()) : "AUTOMATED";
        String catHeader = readSetting("email.category." + category + ".header_html");
        if (isNonBlank(catHeader)) {
            return catHeader;
        }
        return getGlobalLayout().getHeaderHtml();
    }

    public String resolveEffectiveFooter(EmailTemplate template) {
        if (template != null && isNonBlank(template.getFooterHtml())) {
            return template.getFooterHtml();
        }
        String category = template != null ? normalizeCategory(template.getCategory()) : "AUTOMATED";
        String catFooter = readSetting("email.category." + category + ".footer_html");
        if (isNonBlank(catFooter)) {
            return catFooter;
        }
        return getGlobalLayout().getFooterHtml();
    }

    public RenderedEmail render(String templateKey, String subjectOverride, Map<String, String> variables) {
        return render(templateKey, subjectOverride, null, variables, null, null);
    }

    public RenderedEmail render(
            String templateKey,
            String subjectOverride,
            String htmlOverride,
            Map<String, String> variables,
            String senderEmailOverride,
            String senderNameOverride
    ) {
        Optional<EmailTemplate> dbOpt = (templateKey != null && !templateKey.isBlank())
                ? emailTemplateRepository.findByTemplateKey(templateKey.trim())
                : Optional.empty();

        EmailTemplate t = dbOpt.orElse(null);
        boolean active = t == null || Boolean.TRUE.equals(t.getIsActive());
        String category = t != null ? normalizeCategory(t.getCategory()) : "AUTOMATED";

        String rawHtml = isNonBlank(htmlOverride)
                ? htmlOverride
                : (t != null && isNonBlank(t.getHtmlContent()) ? t.getHtmlContent() : loadClasspathTemplate(templateKey));

        if (!isNonBlank(rawHtml)) {
            rawHtml = """
                <div style="padding: 28px; background-color: #ffffff; color: #1e293b; border: 1px solid #e2e8f0;">
                    <h2 style="margin: 0 0 14px 0; font-size: 20px; font-weight: 700; color: #0f172a;">{{SUBJECT}}</h2>
                    <p style="margin: 0 0 16px 0; font-size: 14px; line-height: 1.7; color: #334155; white-space: pre-wrap;">{{MESSAGE}}</p>
                </div>
                """;
        }

        String header = resolveEffectiveHeader(t);
        String footer = resolveEffectiveFooter(t);
        String combinedHtml = applyLayout(rawHtml, header, footer);

        String rawSubject = isNonBlank(subjectOverride)
                ? subjectOverride
                : (t != null && isNonBlank(t.getSubject()) ? t.getSubject() : "Webliix Hub Notification");

        String finalHtml = substituteVariables(combinedHtml, variables);
        String finalSubject = substituteVariables(rawSubject, variables);
        String finalPlain = (t != null && isNonBlank(t.getPlainTextContent()))
                ? substituteVariables(t.getPlainTextContent(), variables)
                : null;

        String defaultSenderEmail = switch (category) {
            case "SUPPORT" -> "support@webliix.com";
            case "MANUAL" -> "contact@webliix.com";
            default -> "noreply@webliix.com";
        };
        String senderEmail = isNonBlank(senderEmailOverride)
                ? senderEmailOverride.trim()
                : (t != null && isNonBlank(t.getSenderEmail()) ? t.getSenderEmail().trim() : defaultSenderEmail);

        String defaultSenderName = senderEmail.toLowerCase(Locale.ROOT).contains("support")
                ? "Webliix Support"
                : "Webliix Team";
        String senderName = isNonBlank(senderNameOverride)
                ? senderNameOverride.trim()
                : (t != null && isNonBlank(t.getSenderName()) ? t.getSenderName().trim() : defaultSenderName);

        return new RenderedEmail(templateKey, category, finalSubject, finalHtml, finalPlain, senderEmail, senderName, active);
    }

    public static String applyLayout(String body, String header, String footer) {
        if (body == null) return "";
        String result = body;

        // 1. Header placement
        if (isNonBlank(header)) {
            if (result.contains("{{HEADER}}")) {
                result = result.replace("{{HEADER}}", header);
            } else if (result.matches("(?s).*<!--\\s*Header\\s*-->.*?</tr>.*")) {
                result = result.replaceAll("(?s)<!--\\s*Header\\s*-->.*?</tr>",
                        "<!-- Header -->\n<tr><td style=\"padding: 0;\">" + Matcher.quoteReplacement(header) + "</td></tr>");
            } else if (result.contains("<!-- Header -->")) {
                result = result.replace("<!-- Header -->", header);
            } else if (result.matches("(?i).*<body[^>]*>.*")) {
                result = result.replaceFirst("(?i)(<body[^>]*>)", "$1\n" + Matcher.quoteReplacement(header));
            } else {
                result = header + "\n" + result;
            }
        } else {
            result = result.replace("{{HEADER}}", "");
        }

        // 2. Footer placement
        if (isNonBlank(footer)) {
            if (result.contains("{{FOOTER}}")) {
                result = result.replace("{{FOOTER}}", footer);
            } else if (result.matches("(?s).*<!--\\s*Footer\\s*-->.*?</tr>.*")) {
                result = result.replaceAll("(?s)<!--\\s*Footer\\s*-->.*?</tr>",
                        "<!-- Footer -->\n<tr><td style=\"padding: 0;\">" + Matcher.quoteReplacement(footer) + "</td></tr>");
            } else if (result.contains("<!-- Footer -->")) {
                result = result.replace("<!-- Footer -->", footer);
            } else if (result.matches("(?i).*</body>.*")) {
                result = result.replaceFirst("(?i)(</body>)", Matcher.quoteReplacement(footer) + "\n$1");
            } else {
                result = result + "\n" + footer;
            }
        } else {
            result = result.replace("{{FOOTER}}", "");
        }

        return result;
    }

    public static String substituteVariables(String input, Map<String, String> variables) {
        if (input == null) return "";
        // Normalize any leftover paired [LEGACY]{{TOKEN}} strings from pre-V70 DB templates
        String out = input.replaceAll("\\[[A-Z0-9_]+\\](\\{\\{[A-Za-z0-9_]+\\}\\})", "$1");
        if (variables == null || variables.isEmpty()) return out;

        for (Map.Entry<String, String> entry : variables.entrySet()) {
            String key = entry.getKey();
            if (key == null || key.isBlank()) continue;
            String val = entry.getValue() != null ? entry.getValue() : "";
            String upper = key.toUpperCase(Locale.ROOT);
            String lower = key.toLowerCase(Locale.ROOT);
            out = out.replace("{{" + key + "}}", val)
                     .replace("{{" + upper + "}}", val)
                     .replace("{{" + lower + "}}", val)
                     .replace("[" + upper + "]", val);
        }
        return out;
    }

    public String loadClasspathTemplate(String templateName) {
        if (!isNonBlank(templateName)) return null;
        try (InputStream is = getClass().getResourceAsStream("/templates/emails/" + templateName + ".html")) {
            if (is != null) {
                return new String(is.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            log.error("Failed to load classpath email template: {}", templateName, e);
        }
        return null;
    }

    private String readSetting(String key) {
        try {
            SystemSetting s = settingsCacheService.getByKey(key);
            return s != null ? s.getSettingValue() : null;
        } catch (Exception ex) {
            return null;
        }
    }

    private static boolean isNonBlank(String value) {
        return value != null && !value.isBlank();
    }

    /**
     * Converts plain multi-line text messages into clean HTML paragraphs/breaks for {{MESSAGE}},
     * while preserving intentionally authored HTML markup.
     */
    public static String toEmailBodyHtml(String message) {
        if (message == null || message.isBlank()) return "";
        String trimmed = message.trim();
        if (trimmed.matches("(?s).*<(?:p|div|br|table|ul|ol|h[1-6]|strong|em|a)\\b[^>]*>.*")) {
            return trimmed;
        }
        String escaped = trimmed
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
        return escaped.replace("\r\n", "<br/>").replace("\n", "<br/>");
    }
}
