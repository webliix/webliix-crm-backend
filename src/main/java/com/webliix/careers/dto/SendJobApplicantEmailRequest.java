package com.webliix.careers.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SendJobApplicantEmailRequest {
    private String recipientEmail;
    private String recipientName;

    @NotBlank(message = "Email subject is required")
    private String subject;

    @NotBlank(message = "Email message body is required")
    private String message;

    private String ctaText;
    private String ctaUrl;
    private String templateKey;
}
