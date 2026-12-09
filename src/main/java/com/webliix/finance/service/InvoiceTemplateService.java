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

    private final SettingsCacheService settingsCacheService;
    private final SystemSettingRepository systemSettingRepository;
    private final ObjectMapper objectMapper;

    public InvoiceTemplateConfigDto getDefaultConfig() {
        return InvoiceTemplateConfigDto.builder()
                .companyName("Webliix Hub")
                .logoUrl("https://res.cloudinary.com/vhth8clt/image/upload/v1788210409/logo.png")
                .companyAddress("B-34, Galaxy Blue Sapphire Plaza, Greater Noida West Sector 4, UP 201305")
                .companyEmail("contact@webliix.com")
                .companyPhone("+91 93101 81569")
                .companyWebsite("https://webliix.com")
                .taxId("")
                .accentColor("#0f172a")
                .invoiceTitle("INVOICE #{{INVOICE_NUMBER}}")
                .billToLabel("Bill to:")
                .shipToLabel("Project & Delivery Scope:")
                .deliveryMethodText("Digital Delivery / Cloud Production Deployment")
                .paymentTermsText("Contractual Milestone Schedule ({{CURRENCY}})")
                .defaultNotes("Payment is due per agreed project milestone delivery for {{PROJECT_NAME}} ({{PROJECT_CODE}}). For billing assistance contact {{COMPANY_EMAIL}}.")
                .thankYouMessage("Thank you for your business!")
                .signatoryName("Authorized Finance Signatory — Webliix Hub")
                .footerText("B-34, Galaxy Blue Sapphire Plaza, Greater Noida West Sector 4, Uttar Pradesh 201305 | contact@webliix.com | +91 93101 81569 | webliix.com")
                .showProjectDetails(true)
                .showExchangeRateNote(true)
                .customHtmlBody("")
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
                        .description("Customizable Official Invoice & Bill Document Layout with Project Variables")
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
        return InvoiceTemplateConfigDto.builder()
                .companyName(nonBlankOrDefault(incoming.getCompanyName(), defaults.getCompanyName()))
                .logoUrl(nonBlankOrDefault(incoming.getLogoUrl(), defaults.getLogoUrl()))
                .companyAddress(nonBlankOrDefault(incoming.getCompanyAddress(), defaults.getCompanyAddress()))
                .companyEmail(nonBlankOrDefault(incoming.getCompanyEmail(), defaults.getCompanyEmail()))
                .companyPhone(nonBlankOrDefault(incoming.getCompanyPhone(), defaults.getCompanyPhone()))
                .companyWebsite(nonBlankOrDefault(incoming.getCompanyWebsite(), defaults.getCompanyWebsite()))
                .taxId(incoming.getTaxId() != null ? incoming.getTaxId() : defaults.getTaxId())
                .accentColor(nonBlankOrDefault(incoming.getAccentColor(), defaults.getAccentColor()))
                .invoiceTitle(nonBlankOrDefault(incoming.getInvoiceTitle(), defaults.getInvoiceTitle()))
                .billToLabel(nonBlankOrDefault(incoming.getBillToLabel(), defaults.getBillToLabel()))
                .shipToLabel(nonBlankOrDefault(incoming.getShipToLabel(), defaults.getShipToLabel()))
                .deliveryMethodText(nonBlankOrDefault(incoming.getDeliveryMethodText(), defaults.getDeliveryMethodText()))
                .paymentTermsText(nonBlankOrDefault(incoming.getPaymentTermsText(), defaults.getPaymentTermsText()))
                .defaultNotes(nonBlankOrDefault(incoming.getDefaultNotes(), defaults.getDefaultNotes()))
                .thankYouMessage(nonBlankOrDefault(incoming.getThankYouMessage(), defaults.getThankYouMessage()))
                .signatoryName(nonBlankOrDefault(incoming.getSignatoryName(), defaults.getSignatoryName()))
                .footerText(nonBlankOrDefault(incoming.getFooterText(), defaults.getFooterText()))
                .showProjectDetails(incoming.getShowProjectDetails() != null ? incoming.getShowProjectDetails() : defaults.getShowProjectDetails())
                .showExchangeRateNote(incoming.getShowExchangeRateNote() != null ? incoming.getShowExchangeRateNote() : defaults.getShowExchangeRateNote())
                .customHtmlBody(incoming.getCustomHtmlBody() != null ? incoming.getCustomHtmlBody() : "")
                .build();
    }

    private String nonBlankOrDefault(String value, String fallback) {
        return (value != null && !value.isBlank()) ? value.trim() : fallback;
    }
}
