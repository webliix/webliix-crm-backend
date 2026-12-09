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
    private String logoUrl;
    private String companyAddress;
    private String companyEmail;
    private String companyPhone;
    private String companyWebsite;
    private String taxId;
    private String accentColor;
    private String invoiceTitle;
    private String billToLabel;
    private String shipToLabel;
    private String deliveryMethodText;
    private String paymentTermsText;
    private String defaultNotes;
    private String thankYouMessage;
    private String signatoryName;
    private String footerText;
    private Boolean showProjectDetails;
    private Boolean showExchangeRateNote;
    private String customHtmlBody;
}
