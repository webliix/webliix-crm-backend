package com.webliix.finance.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.webliix.finance.dto.InvoiceTemplateConfigDto;
import com.webliix.settings.entity.SystemSetting;
import com.webliix.settings.repository.SystemSettingRepository;
import com.webliix.settings.service.SettingsCacheService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class InvoiceTemplateService {

    public static final String SETTING_KEY = "invoice.document.template";

    private static final String DEFAULT_STARTER_HTML = """
            <div class="inv-doc">
              <header class="inv-header">
                <div class="inv-brand">
                  <img class="inv-logo" src="{{COMPANY_LOGO_URL}}" alt="{{COMPANY_NAME}}" />
                  <div>
                    <h2 class="inv-company">{{COMPANY_NAME}}</h2>
                    <p class="inv-tagline">{{COMPANY_TAGLINE}}</p>
                    <p class="inv-meta-line">{{TAX_LABEL}}: {{TAX_NUMBER}}</p>
                  </div>
                </div>
                <div class="inv-doc-meta">
                  <div class="inv-doc-number">INVOICE #{{INVOICE_NUMBER}}</div>
                  <div>Date: {{ISSUE_DATE}}</div>
                  <div>Due: {{DUE_DATE}}</div>
                  <div>Currency: <strong>{{CURRENCY}}</strong></div>
                  <div class="inv-status">{{STATUS_BADGE_HTML}}</div>
                </div>
              </header>

              <section class="inv-grid">
                <div class="inv-box">
                  <h4>{{BILL_TO_LABEL}}</h4>
                  <p><strong>{{CUSTOMER_COMPANY}}</strong></p>
                  <p>Attn: {{CUSTOMER_NAME}}</p>
                  <p>{{CUSTOMER_COUNTRY}}</p>
                  <p>Client ID: #{{CUSTOMER_ID}}</p>
                </div>
                <div class="inv-box">
                  <h4>{{SHIP_TO_LABEL}}</h4>
                  <p><strong>Project:</strong> {{PROJECT_NAME}}</p>
                  <p><strong>Code:</strong> {{PROJECT_CODE}}</p>
                  <p><strong>Delivery:</strong> {{DELIVERY_METHOD}}</p>
                  <p><strong>Terms:</strong> {{PAYMENT_TERMS}}</p>
                </div>
              </section>

              <table class="inv-table">
                <thead>
                  <tr>
                    <th>Qty</th>
                    <th>#</th>
                    <th>Description</th>
                    <th class="text-right">Unit Price</th>
                    <th class="text-right">Total</th>
                  </tr>
                </thead>
                <tbody>
                  {{ITEMS_ROWS_HTML}}
                </tbody>
              </table>

              <section class="inv-bottom">
                <div class="inv-notes-col">
                  <div class="inv-note-card">
                    <h5>Payment Instructions</h5>
                    <p>{{PAYMENT_INSTRUCTIONS}}</p>
                  </div>
                  {{FX_NOTE_HTML}}
                </div>
                <div class="inv-totals-card">
                  <div class="inv-total-row"><span>Subtotal</span><span>{{SUBTOTAL_AMOUNT}}</span></div>
                  <div class="inv-total-row"><span>Tax</span><span>{{TAX_AMOUNT}}</span></div>
                  <div class="inv-total-row"><span>Discount</span><span>{{DISCOUNT_AMOUNT}}</span></div>
                  <div class="inv-total-row"><span>Paid</span><span class="inv-paid">{{PAID_AMOUNT}}</span></div>
                  <div class="inv-balance-banner">Balance Due: {{PENDING_AMOUNT}}</div>
                  <div class="inv-grand-total"><span>Total ({{CURRENCY}})</span><span>{{TOTAL_AMOUNT}}</span></div>
                </div>
              </section>

              <footer class="inv-footer">
                <p class="inv-thankyou">{{THANK_YOU_MESSAGE}}</p>
                <p class="inv-terms">{{TERMS_AND_CONDITIONS}}</p>
                <p class="inv-signatory">{{SIGNATORY_NAME}}</p>
                <div class="inv-footer-bar">{{FOOTER_TEXT}}</div>
              </footer>
            </div>
            """;

    private static final String DEFAULT_STARTER_CSS = """
            .inv-doc {
              font-family: Inter, -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif;
              color: #0f172a;
              background: #ffffff;
              padding: 24px;
              line-height: 1.5;
            }
            .inv-header {
              display: flex;
              justify-content: space-between;
              align-items: flex-start;
              gap: 16px;
              border-bottom: 2px solid {{ACCENT_COLOR}};
              padding-bottom: 16px;
              margin-bottom: 20px;
              flex-wrap: wrap;
            }
            .inv-brand { display: flex; align-items: center; gap: 12px; }
            .inv-logo { height: 44px; max-width: 160px; object-fit: contain; }
            .inv-company { margin: 0; font-size: 18px; font-weight: 800; color: {{ACCENT_COLOR}}; }
            .inv-tagline, .inv-meta-line { margin: 2px 0 0; font-size: 12px; color: #64748b; }
            .inv-doc-meta { text-align: right; font-size: 12px; color: #334155; }
            .inv-doc-number { font-size: 18px; font-weight: 800; color: {{ACCENT_COLOR}}; margin-bottom: 4px; }
            .inv-status { margin-top: 6px; }
            .inv-grid {
              display: grid;
              grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
              gap: 16px;
              margin-bottom: 20px;
            }
            .inv-box {
              background: #f8fafc;
              border: 1px solid #cbd5e1;
              border-radius: 6px;
              padding: 14px;
              font-size: 13px;
            }
            .inv-box h4 {
              margin: 0 0 8px;
              font-size: 12px;
              text-transform: uppercase;
              letter-spacing: 0.04em;
              color: {{ACCENT_COLOR}};
              border-bottom: 1px solid #e2e8f0;
              padding-bottom: 4px;
            }
            .inv-box p { margin: 3px 0; }
            .inv-table {
              width: 100%;
              border-collapse: collapse;
              margin-bottom: 20px;
              font-size: 13px;
              border: 1px solid #cbd5e1;
            }
            .inv-table th {
              background: {{ACCENT_COLOR}};
              color: #ffffff;
              text-align: left;
              padding: 10px 12px;
              font-weight: 700;
            }
            .inv-table td {
              padding: 10px 12px;
              border-top: 1px solid #e2e8f0;
            }
            .inv-table tr:nth-child(even) td { background: #f8fafc; }
            .text-right { text-align: right !important; }
            .inv-bottom {
              display: grid;
              grid-template-columns: 1.2fr 0.9fr;
              gap: 20px;
              align-items: start;
              margin-bottom: 24px;
            }
            @media (max-width: 640px) {
              .inv-bottom { grid-template-columns: 1fr; }
              .inv-doc-meta { text-align: left; }
            }
            .inv-note-card {
              background: #f8fafc;
              border: 1px solid #cbd5e1;
              border-radius: 6px;
              padding: 12px 14px;
              font-size: 12.5px;
              color: #334155;
            }
            .inv-note-card h5 { margin: 0 0 6px; font-size: 11px; text-transform: uppercase; color: {{ACCENT_COLOR}}; }
            .inv-note-card p { margin: 0; white-space: pre-wrap; }
            .inv-totals-card {
              background: #f8fafc;
              border: 1px solid #cbd5e1;
              border-radius: 6px;
              padding: 14px 16px;
              font-size: 13px;
            }
            .inv-total-row {
              display: flex;
              justify-content: space-between;
              padding: 4px 0;
              color: #475569;
            }
            .inv-paid { color: #15803d; font-weight: 700; }
            .inv-balance-banner {
              margin: 10px 0;
              padding: 8px 10px;
              background: #fef3c7;
              border: 1px solid #f59e0b;
              border-radius: 5px;
              text-align: center;
              font-weight: 800;
              color: #92400e;
              font-size: 12.5px;
            }
            .inv-grand-total {
              display: flex;
              justify-content: space-between;
              border-top: 2px solid #cbd5e1;
              padding-top: 10px;
              margin-top: 6px;
              font-size: 16px;
              font-weight: 900;
              color: {{ACCENT_COLOR}};
            }
            .inv-footer {
              border-top: 1px dashed #cbd5e1;
              padding-top: 14px;
              font-size: 12px;
              color: #475569;
            }
            .inv-thankyou { font-weight: 700; font-style: italic; font-size: 14px; color: #0f172a; margin: 0 0 6px; }
            .inv-terms { white-space: pre-wrap; margin: 0 0 8px; }
            .inv-signatory { font-weight: 600; margin: 0 0 12px; }
            .inv-footer-bar {
              border-top: 2px solid {{ACCENT_COLOR}};
              padding-top: 10px;
              text-align: center;
              font-weight: 700;
              font-size: 11px;
              color: #334155;
            }
            """;

    private final SettingsCacheService settingsCacheService;
    private final SystemSettingRepository systemSettingRepository;
    private final ObjectMapper objectMapper;

    public InvoiceTemplateConfigDto getDefaultConfig() {
        return InvoiceTemplateConfigDto.builder()
                .companyName("Webliix Hub")
                .companyTagline("Web Design, SaaS & Digital Growth Engineering")
                .logoUrl("https://res.cloudinary.com/vhth8clt/image/upload/v1788210409/logo.png")
                .companyAddress("B-34, Galaxy Blue Sapphire Plaza, Greater Noida West Sector 4, UP 201305")
                .companyEmail("contact@webliix.com")
                .companyPhone("+91 93101 81569")
                .companyWebsite("https://webliix.com")
                .taxId("")
                .taxLabel("Tax ID / GSTIN")
                .taxRegistrationNumber("")
                .accentColor("#0f172a")
                .invoiceTitle("INVOICE #{{INVOICE_NUMBER}}")
                .titleText("INVOICE #{{INVOICE_NUMBER}}")
                .headerNote("Official billing statement for {{PROJECT_NAME}} ({{PROJECT_CODE}})")
                .billToLabel("Bill to:")
                .shipToLabel("Project & Delivery Scope:")
                .deliveryMethodText("Digital Delivery / Cloud Production Deployment")
                .paymentTermsText("Contractual Milestone Schedule ({{CURRENCY}})")
                .paymentInstructions("Payment is due per agreed project milestone delivery for {{PROJECT_NAME}} ({{PROJECT_CODE}}). For billing assistance contact {{COMPANY_EMAIL}}.")
                .termsAndConditions("All source code and deliverables transfer upon milestone settlement.")
                .defaultNotes("Payment is due per agreed project milestone delivery for {{PROJECT_NAME}} ({{PROJECT_CODE}}). For billing assistance contact {{COMPANY_EMAIL}}.")
                .thankYouMessage("Thank you for your business!")
                .signatoryName("Authorized Finance Signatory — Webliix Hub")
                .footerText("B-34, Galaxy Blue Sapphire Plaza, Greater Noida West Sector 4, Uttar Pradesh 201305 | contact@webliix.com | +91 93101 81569 | webliix.com")
                .showProjectDetails(true)
                .showExchangeRateNote(true)
                .showCustomerAddress(true)
                .showTaxRegistration(true)
                .useCustomHtml(false)
                .customHtmlBody(DEFAULT_STARTER_HTML)
                .customCss(DEFAULT_STARTER_CSS)
                .build();
    }

    public InvoiceTemplateConfigDto getTemplateConfig() {
        InvoiceTemplateConfigDto defaults = getDefaultConfig();
        try {
            SystemSetting setting = settingsCacheService.getByKey(SETTING_KEY);
            if (setting != null && setting.getSettingValue() != null && !setting.getSettingValue().isBlank()) {
                InvoiceTemplateConfigDto saved = objectMapper.readValue(setting.getSettingValue(), InvoiceTemplateConfigDto.class);
                return mergeWithDefaults(saved, defaults);
            }
        } catch (Exception ex) {
            log.warn("Could not parse saved invoice document template config, falling back to defaults: {}", ex.getMessage());
        }
        return defaults;
    }

    @Transactional
    public InvoiceTemplateConfigDto updateTemplateConfig(InvoiceTemplateConfigDto dto) {
        InvoiceTemplateConfigDto merged = mergeWithDefaults(dto, getDefaultConfig());
        try {
            String json = objectMapper.writeValueAsString(merged);
            SystemSetting setting = systemSettingRepository.findBySettingKey(SETTING_KEY).orElse(null);
            if (setting == null) {
                setting = SystemSetting.builder()
                        .settingKey(SETTING_KEY)
                        .settingValue(json)
                        .settingGroup("INVOICE_TEMPLATE")
                        .dataType("JSON")
                        .description("Customizable Official Invoice & Bill Document Layout with Project Variables and HTML/CSS")
                        .editable(true)
                        .createdAt(LocalDateTime.now())
                        .updatedAt(LocalDateTime.now())
                        .build();
            } else {
                setting.setSettingValue(json);
                setting.setUpdatedAt(LocalDateTime.now());
            }
            systemSettingRepository.save(setting);
            settingsCacheService.reloadCache();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to save invoice template configuration: " + ex.getMessage(), ex);
        }
        return merged;
    }

    @Transactional
    public InvoiceTemplateConfigDto resetTemplateConfig() {
        return updateTemplateConfig(getDefaultConfig());
    }

    private InvoiceTemplateConfigDto mergeWithDefaults(InvoiceTemplateConfigDto incoming, InvoiceTemplateConfigDto defaults) {
        if (incoming == null) return defaults;
        String resolvedTitle = nonBlankOrDefault(
                incoming.getTitleText(),
                nonBlankOrDefault(incoming.getInvoiceTitle(), defaults.getTitleText())
        );
        String resolvedTaxNumber = incoming.getTaxRegistrationNumber() != null
                ? incoming.getTaxRegistrationNumber()
                : (incoming.getTaxId() != null ? incoming.getTaxId() : defaults.getTaxRegistrationNumber());
        String resolvedPaymentInstructions = nonBlankOrDefault(
                incoming.getPaymentInstructions(),
                nonBlankOrDefault(incoming.getDefaultNotes(), defaults.getPaymentInstructions())
        );

        return InvoiceTemplateConfigDto.builder()
                .companyName(nonBlankOrDefault(incoming.getCompanyName(), defaults.getCompanyName()))
                .companyTagline(incoming.getCompanyTagline() != null ? incoming.getCompanyTagline() : defaults.getCompanyTagline())
                .logoUrl(nonBlankOrDefault(incoming.getLogoUrl(), defaults.getLogoUrl()))
                .companyAddress(nonBlankOrDefault(incoming.getCompanyAddress(), defaults.getCompanyAddress()))
                .companyEmail(nonBlankOrDefault(incoming.getCompanyEmail(), defaults.getCompanyEmail()))
                .companyPhone(nonBlankOrDefault(incoming.getCompanyPhone(), defaults.getCompanyPhone()))
                .companyWebsite(nonBlankOrDefault(incoming.getCompanyWebsite(), defaults.getCompanyWebsite()))
                .taxId(resolvedTaxNumber)
                .taxLabel(nonBlankOrDefault(incoming.getTaxLabel(), defaults.getTaxLabel()))
                .taxRegistrationNumber(resolvedTaxNumber)
                .accentColor(nonBlankOrDefault(incoming.getAccentColor(), defaults.getAccentColor()))
                .invoiceTitle(resolvedTitle)
                .titleText(resolvedTitle)
                .headerNote(incoming.getHeaderNote() != null ? incoming.getHeaderNote() : defaults.getHeaderNote())
                .billToLabel(nonBlankOrDefault(incoming.getBillToLabel(), defaults.getBillToLabel()))
                .shipToLabel(nonBlankOrDefault(incoming.getShipToLabel(), defaults.getShipToLabel()))
                .deliveryMethodText(nonBlankOrDefault(incoming.getDeliveryMethodText(), defaults.getDeliveryMethodText()))
                .paymentTermsText(nonBlankOrDefault(incoming.getPaymentTermsText(), defaults.getPaymentTermsText()))
                .paymentInstructions(resolvedPaymentInstructions)
                .termsAndConditions(incoming.getTermsAndConditions() != null ? incoming.getTermsAndConditions() : defaults.getTermsAndConditions())
                .defaultNotes(resolvedPaymentInstructions)
                .thankYouMessage(nonBlankOrDefault(incoming.getThankYouMessage(), defaults.getThankYouMessage()))
                .signatoryName(nonBlankOrDefault(incoming.getSignatoryName(), defaults.getSignatoryName()))
                .footerText(nonBlankOrDefault(incoming.getFooterText(), defaults.getFooterText()))
                .showProjectDetails(incoming.getShowProjectDetails() != null ? incoming.getShowProjectDetails() : defaults.getShowProjectDetails())
                .showExchangeRateNote(incoming.getShowExchangeRateNote() != null ? incoming.getShowExchangeRateNote() : defaults.getShowExchangeRateNote())
                .showCustomerAddress(incoming.getShowCustomerAddress() != null ? incoming.getShowCustomerAddress() : defaults.getShowCustomerAddress())
                .showTaxRegistration(incoming.getShowTaxRegistration() != null ? incoming.getShowTaxRegistration() : defaults.getShowTaxRegistration())
                .useCustomHtml(Boolean.TRUE.equals(incoming.getUseCustomHtml()))
                .customHtmlBody(nonBlankOrDefault(incoming.getCustomHtmlBody(), defaults.getCustomHtmlBody()))
                .customCss(nonBlankOrDefault(incoming.getCustomCss(), defaults.getCustomCss()))
                .build();
    }

    private String nonBlankOrDefault(String value, String fallback) {
        return (value != null && !value.isBlank()) ? value.trim() : fallback;
    }
}
