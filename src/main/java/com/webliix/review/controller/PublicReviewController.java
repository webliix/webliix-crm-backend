package com.webliix.review.controller;

import com.webliix.review.dto.CreateReviewRequest;
import com.webliix.review.dto.ReviewDTO;
import com.webliix.review.service.ReviewService;
import com.webliix.security.service.RateLimiterService;
import com.webliix.shared.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequestMapping({"/api/v1/public/reviews", "/api/public/reviews"})
@RequiredArgsConstructor
public class PublicReviewController {

    private final ReviewService reviewService;
    private final RateLimiterService rateLimiterService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<ReviewDTO>>> getPublicApprovedReviews() {
        List<ReviewDTO> response = reviewService.getPublicApprovedReviews();
        return ResponseEntity.ok(ApiResponse.<List<ReviewDTO>>builder()
                .success(true)
                .message("Public approved reviews fetched")
                .data(response)
                .build());
    }

    @PostMapping
    public ResponseEntity<ApiResponse<ReviewDTO>> submitPublicReview(
            @Valid @RequestBody CreateReviewRequest request,
            HttpServletRequest httpRequest) {
        String clientIp = getClientIp(httpRequest);
        rateLimiterService.checkRateLimit("public-review:" + clientIp, 5, 900, "public review submission");

        if (request.getHoneypot() != null && !request.getHoneypot().isBlank()) {
            log.warn("Blocked bot review submission via honeypot from IP: {}", clientIp);
            return ResponseEntity.ok(ApiResponse.<ReviewDTO>builder()
                    .success(true)
                    .message("Thank you for submitting your feedback! Your review has been received for moderation.")
                    .build());
        }
        if (request.getSubmissionTimestamp() != null && request.getSubmissionTimestamp() > 0) {
            long elapsed = System.currentTimeMillis() - request.getSubmissionTimestamp();
            if (elapsed >= 0 && elapsed < 1200) {
                log.warn("Blocked bot review submission via fast submit ({}ms) from IP: {}", elapsed, clientIp);
                return ResponseEntity.ok(ApiResponse.<ReviewDTO>builder()
                        .success(true)
                        .message("Thank you for submitting your feedback! Your review has been received for moderation.")
                        .build());
            }
        }

        ReviewDTO response = reviewService.submitPublicReview(request);
        return ResponseEntity.ok(ApiResponse.<ReviewDTO>builder()
                .success(true)
                .message("Thank you for submitting your feedback! Your review has been received for moderation.")
                .data(response)
                .build());
    }

    private String getClientIp(HttpServletRequest request) {
        String xf = request != null ? request.getHeader("X-Forwarded-For") : null;
        if (xf != null && !xf.isBlank()) return xf.split(",")[0].trim();
        return request != null && request.getRemoteAddr() != null ? request.getRemoteAddr() : "127.0.0.1";
    }
}
