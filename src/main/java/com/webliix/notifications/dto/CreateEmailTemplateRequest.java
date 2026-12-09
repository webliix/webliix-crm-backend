package com.webliix.notifications.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateEmailTemplateRequest {
    @NotBlank(message = "Template key is required")
    private String templateKey;

    private String category;

    @NotBlank(message = "Subject is required")
    private String subject;

    @NotBlank(message = "HTML content is required")
    private String htmlContent;

    private String plainTextContent;
    private String headerHtml;
    private String footerHtml;
    private String senderEmail;
    private String senderName;
    private String description;
    private String sampleVariables;
    private Boolean isActive;
}
