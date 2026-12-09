package com.webliix.crm.lead.controller;

import com.webliix.crm.lead.dto.PublicLeadRequest;
import com.webliix.crm.lead.dto.PublicLeadResponse;
import com.webliix.crm.lead.dto.VeytableLeadRequest;
import com.webliix.crm.lead.dto.VeytableLeadResponse;
import com.webliix.crm.lead.service.LeadService;
import com.webliix.security.service.RateLimiterService;
import com.webliix.shared.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

@Slf4j
@RestController
@RequestMapping({"/api/v1/public/leads", "/api/public/leads", "/api/v1/public/veytable", "/api/public/veytable"})
@RequiredArgsConstructor
public class PublicLeadController {

    private final LeadService leadService;
    private final RateLimiterService rateLimiterService;

    @PostMapping
    public ResponseEntity<ApiResponse<PublicLeadResponse>> capturePublicLead(
            @Valid @RequestBody PublicLeadRequest request,
            HttpServletRequest httpRequest
    ) {
        String clientIp = getClientIp(httpRequest);

        // 1. Server-side Rate Limiting (10 form submissions per 15 mins per IP/email)
        rateLimiterService.checkRateLimit("public-lead:" + clientIp, 10, 900, "lead inquiry submission");
        if (request.getEmail() != null && !request.getEmail().isBlank()) {
            rateLimiterService.checkRateLimit("public-lead-email:" + request.getEmail().trim().toLowerCase(), 5, 900, "lead inquiry submission");
        }

        // 2. Anti-Spam / Honeypot & Bot Defense Validation
        if (isBotSubmission(request.getName(), request.getCompanyName(), request.getHoneypot(), request.getSubmissionTimestamp(),
                request.getHumanCheckAnswer(), request.getHumanCheckExpected(), clientIp)) {
            PublicLeadResponse fakeResponse = PublicLeadResponse.builder()
                    .leadId(0L)
                    .contactPerson(request.getName())
                    .email(request.getEmail())
                    .status("NEW")
                    .message("Thank you for contacting Webliix! We have received your inquiry.")
                    .createdAt(LocalDateTime.now())
                    .build();

            return ResponseEntity.ok(ApiResponse.<PublicLeadResponse>builder()
                    .success(true)
                    .message("Thank you for contacting Webliix!")
                    .data(fakeResponse)
                    .build());
        }

        // 3. Delegate lead processing to service (which publishes PublicLeadSubmittedEvent)
        PublicLeadResponse response = leadService.createPublicLead(request);

        return ResponseEntity.ok(ApiResponse.<PublicLeadResponse>builder()
                .success(true)
                .message("Thank you for contacting Webliix! We have received your inquiry and sent a confirmation email.")
                .data(response)
                .build());
    }

    /**
     * Public Form Ingestion Endpoint for Veytable (veytable.webliix.com).
     * Accepts restaurant inquiry form data, enforces IP and email rate limiting,
     * traps automated bots with honeypot validation, saves lead to CRM,
     * and sends automated branded thank-you email using the CRM template.
     */
    @PostMapping({"/veytable", "/veytable/lead", "/lead"})
    public ResponseEntity<ApiResponse<VeytableLeadResponse>> captureVeytableLead(
            @Valid @RequestBody VeytableLeadRequest request,
            HttpServletRequest httpRequest
    ) {
        String clientIp = getClientIp(httpRequest);

        // 1. Server-side Rate Limiting (10 submissions per 15 minutes per IP; 5 per email)
        rateLimiterService.checkRateLimit("veytable-lead:" + clientIp, 10, 900, "Veytable restaurant enquiry");
        if (request.getWorkEmail() != null && !request.getWorkEmail().isBlank()) {
            rateLimiterService.checkRateLimit("veytable-lead-email:" + request.getWorkEmail().trim().toLowerCase(), 5, 900, "Veytable restaurant enquiry");
        }

        // 2. Anti-Spam Honeypot Trap
        if (request.getHoneypot() != null && !request.getHoneypot().isBlank()) {
            log.warn("Veytable bot submission trapped and ignored via honeypot from IP: {}", clientIp);
            VeytableLeadResponse fakeResponse = VeytableLeadResponse.builder()
                    .leadId(0L)
                    .restaurantName(request.getRestaurantName())
                    .contactPerson(request.getYourName())
                    .email(request.getWorkEmail())
                    .status("NEW")
                    .emailSent(true)
                    .message("Thank you for contacting Veytable! We have received your inquiry.")
                    .createdAt(LocalDateTime.now())
                    .build();

            return ResponseEntity.ok(ApiResponse.<VeytableLeadResponse>builder()
                    .success(true)
                    .message("Thank you for contacting Veytable!")
                    .data(fakeResponse)
                    .build());
        }

        // 3. Anti-Bot Fast-Submit Trap (Reject humanly impossible submit times < 1.2s)
        if (request.getSubmissionTimestamp() != null) {
            long now = System.currentTimeMillis();
            long elapsedMs = now - request.getSubmissionTimestamp();
            if (elapsedMs > 0 && elapsedMs < 1200) {
                log.warn("Veytable bot detected via sub-second submission ({} ms) from IP: {}", elapsedMs, clientIp);
                VeytableLeadResponse fakeResponse = VeytableLeadResponse.builder()
                        .leadId(0L)
                        .restaurantName(request.getRestaurantName())
                        .contactPerson(request.getYourName())
                        .email(request.getWorkEmail())
                        .status("NEW")
                        .emailSent(true)
                        .message("Thank you for contacting Veytable!")
                        .createdAt(LocalDateTime.now())
                        .build();

                return ResponseEntity.ok(ApiResponse.<VeytableLeadResponse>builder()
                        .success(true)
                        .message("Thank you for contacting Veytable!")
                        .data(fakeResponse)
                        .build());
            }
        }

        // 4. Delegate lead creation, CRM notification, and thank-you email dispatch
        VeytableLeadResponse response = leadService.createVeytableLead(request);

        return ResponseEntity.ok(ApiResponse.<VeytableLeadResponse>builder()
                .success(true)
                .message("Thank you for contacting Veytable! We have received your inquiry and sent a confirmation email.")
                .data(response)
                .build());
    }

    private boolean isBotSubmission(
            String name,
            String company,
            String honeypot,
            Long formLoadedAtMs,
            String humanCheckAnswer,
            String humanCheckExpected,
            String clientIp) {
        if (honeypot != null && !honeypot.isBlank()) {
            log.warn("Spam bot submission blocked via honeypot field from IP: {}", clientIp);
            return true;
        }
        if (formLoadedAtMs != null && formLoadedAtMs > 0) {
            long elapsedMs = System.currentTimeMillis() - formLoadedAtMs;
            if (elapsedMs >= 0 && elapsedMs < 1200) {
                log.warn("Spam bot detected via fast submission ({} ms) from IP: {}", elapsedMs, clientIp);
                return true;
            }
        }
        if (humanCheckExpected != null && !humanCheckExpected.isBlank()) {
            String ans = humanCheckAnswer != null ? humanCheckAnswer.trim() : "";
            if (!ans.equalsIgnoreCase(humanCheckExpected.trim())) {
                throw new IllegalArgumentException("Human verification answer is incorrect. Please check your answer and try again.");
            }
        }
        String joinedIdentity = ((name != null ? name : "") + " " + (company != null ? company : "")).toLowerCase();
        if (joinedIdentity.contains("http://") || joinedIdentity.contains("https://") || joinedIdentity.contains("www.")) {
            log.warn("Spam bot detected via URL injection in identity fields from IP: {}", clientIp);
            return true;
        }
        return false;
    }

    private String getClientIp(HttpServletRequest request) {
        String xfHeader = request.getHeader("X-Forwarded-For");
        if (xfHeader == null || xfHeader.isEmpty()) {
            return request.getRemoteAddr() != null ? request.getRemoteAddr() : "127.0.0.1";
        }
        return xfHeader.split(",")[0].trim();
    }
}
