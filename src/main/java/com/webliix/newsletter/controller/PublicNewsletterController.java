package com.webliix.newsletter.controller;

import com.webliix.newsletter.dto.NewsletterSubscribeRequest;
import com.webliix.newsletter.dto.NewsletterSubscriberResponse;
import com.webliix.newsletter.service.NewsletterService;
import com.webliix.security.service.RateLimiterService;
import com.webliix.shared.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequestMapping("/api/v1/public/newsletter")
@RequiredArgsConstructor
public class PublicNewsletterController {

    private final NewsletterService newsletterService;
    private final RateLimiterService rateLimiterService;

    @PostMapping("/subscribe")
    public ResponseEntity<ApiResponse<NewsletterSubscriberResponse>> subscribe(
            @Valid @RequestBody NewsletterSubscribeRequest request,
            HttpServletRequest httpRequest
    ) {
        String xf = httpRequest != null ? httpRequest.getHeader("X-Forwarded-For") : null;
        String clientIp = (xf != null && !xf.isBlank()) ? xf.split(",")[0].trim() : (httpRequest != null && httpRequest.getRemoteAddr() != null ? httpRequest.getRemoteAddr() : "127.0.0.1");
        rateLimiterService.checkRateLimit("newsletter-sub:" + clientIp, 8, 900, "newsletter subscription");

        if (request.getHoneypot() != null && !request.getHoneypot().isBlank()) {
            log.warn("Blocked bot newsletter subscription via honeypot from IP: {}", clientIp);
            return ResponseEntity.ok(ApiResponse.<NewsletterSubscriberResponse>builder()
                    .success(true)
                    .message("Thank you for subscribing!")
                    .build());
        }

        NewsletterSubscriberResponse response = newsletterService.subscribe(request);
        return ResponseEntity.ok(ApiResponse.<NewsletterSubscriberResponse>builder()
                .success(true)
                .message(response.getMessage())
                .data(response)
                .build());
    }

    @PostMapping("/unsubscribe")
    public ResponseEntity<ApiResponse<Void>> unsubscribe(@RequestParam String token) {
        newsletterService.unsubscribe(token);
        return ResponseEntity.ok(ApiResponse.<Void>builder()
                .success(true)
                .message("You have been unsubscribed successfully.")
                .build());
    }
}
