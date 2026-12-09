package com.webliix.finance.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InvoiceTemplateConfigDto {
    private String companyName;
    private String companyTagline;
    private String logoUrl;
    private String companyAddress;
    private String companyEmail;
    private String companyPhone;
    private String companyWebsite;
    private String taxId;
    private String taxLabel;
    private String taxRegistrationNumber;
    private String accentColor;
    private String invoiceTitle;
    private String titleText;
    private String headerNote;
    private String billToLabel;
    private String shipToLabel;
    private String deliveryMethodText;
    private String paymentTermsText;
    private String paymentInstructions;
    private String termsAndConditions;
    private String defaultNotes;
    private String thankYouMessage;
    private String signatoryName;
    private String footerText;
    private Boolean showProjectDetails;
    private Boolean showExchangeRateNote;
    private Boolean showCustomerAddress;
    private Boolean showTaxRegistration;
    private Boolean useCustomHtml;
    private String customHtmlBody;
    private String customCss;
}
