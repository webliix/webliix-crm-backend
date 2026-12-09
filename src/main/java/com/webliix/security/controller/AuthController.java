package com.webliix.security.controller;

import com.webliix.security.dto.*;
import com.webliix.security.service.AuthService;
import com.webliix.shared.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final com.webliix.security.service.UserSessionService userSessionService;
    private final com.webliix.security.repository.UserRepository userRepository;

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.ok(authService.register(request));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest servletRequest) {
        return ResponseEntity.ok(authService.login(request, servletRequest));
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<ApiResponse<String>> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request,
            HttpServletRequest servletRequest) {
        String msg = authService.forgotPassword(request, servletRequest);
        return ResponseEntity.ok(ApiResponse.<String>builder().success(true).message(msg).data(msg).build());
    }

    @PostMapping("/logout")
    @com.webliix.security.annotation.RequirePermission(anyOf = {"DASHBOARD_VIEW", "EMPLOYEE_PORTAL_ACCESS", "CLIENT_PORTAL_ACCESS"})
    public ResponseEntity<ApiResponse<Void>> logout(
            Authentication auth,
            HttpServletRequest servletRequest) {
        var user = resolveAuthenticatedUser(auth);
        String currentSessionId = servletRequest != null ? (String) servletRequest.getAttribute("CURRENT_SESSION_ID") : null;
        userSessionService.revokeSessionBySessionId(user.getId(), currentSessionId);
        return ResponseEntity.ok(ApiResponse.<Void>builder().success(true).message("Logged out successfully").build());
    }

    @PostMapping("/verify-reset-otp")
    public ResponseEntity<ApiResponse<VerifyResetOtpResponse>> verifyResetOtp(@Valid @RequestBody VerifyResetOtpRequest request) {
        VerifyResetOtpResponse res = authService.verifyResetOtp(request);
        return ResponseEntity.ok(ApiResponse.<VerifyResetOtpResponse>builder().success(true).message(res.getMessage()).data(res).build());
    }

    @PostMapping("/reset-password")
    public ResponseEntity<ApiResponse<String>> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request);
        return ResponseEntity.ok(ApiResponse.<String>builder().success(true).message("Password reset successfully. You may now log in with your new password.").build());
    }

    @PostMapping("/verify-email")
    public ResponseEntity<AuthResponse> verifyEmail(@Valid @RequestBody VerifyEmailRequest request) {
        return ResponseEntity.ok(authService.verifyEmail(request));
    }

    @PostMapping("/resend-verification-otp")
    public ResponseEntity<ApiResponse<String>> resendVerificationOtp(@Valid @RequestBody ResendOtpRequest request) {
        authService.resendVerificationOtp(request);
        return ResponseEntity.ok(ApiResponse.<String>builder().success(true).message("Verification code sent successfully to your email.").build());
    }

    @GetMapping("/me")
    @com.webliix.security.annotation.RequirePermission(anyOf = {"DASHBOARD_VIEW", "EMPLOYEE_PORTAL_ACCESS", "CLIENT_PORTAL_ACCESS"})
    public ResponseEntity<ApiResponse<AuthMeResponse>> getCurrentUser(Authentication auth) {
        if (auth == null || !auth.isAuthenticated()) {
            return ResponseEntity.status(401).body(ApiResponse.<AuthMeResponse>builder().success(false).message("Unauthorized").build());
        }
        AuthMeResponse me = authService.getAuthMe(auth);
        return ResponseEntity.ok(ApiResponse.<AuthMeResponse>builder().success(true).message("Profile retrieved successfully").data(me).build());
    }

    @PutMapping("/profile")
    @com.webliix.security.annotation.RequirePermission(anyOf = {"DASHBOARD_VIEW", "EMPLOYEE_PORTAL_ACCESS", "CLIENT_PORTAL_ACCESS"})
    public ResponseEntity<ApiResponse<UserProfileResponse>> updateProfile(
            @AuthenticationPrincipal UserDetails userDetails,
            @Valid @RequestBody UpdateProfileRequest request
    ) {
        if (userDetails == null) {
            return ResponseEntity.status(401).body(ApiResponse.<UserProfileResponse>builder().success(false).message("Unauthorized").build());
        }
        UserProfileResponse profile = authService.updateProfile(userDetails.getUsername(), request);
        return ResponseEntity.ok(ApiResponse.<UserProfileResponse>builder().success(true).message("Profile updated successfully").data(profile).build());
    }

    @PutMapping("/change-password")
    @com.webliix.security.annotation.RequirePermission(anyOf = {"DASHBOARD_VIEW", "EMPLOYEE_PORTAL_ACCESS", "CLIENT_PORTAL_ACCESS"})
    public ResponseEntity<ApiResponse<Void>> changePassword(
            @AuthenticationPrincipal UserDetails userDetails,
            @Valid @RequestBody ChangePasswordRequest request
    ) {
        if (userDetails == null) {
            return ResponseEntity.status(401).body(ApiResponse.<Void>builder().success(false).message("Unauthorized").build());
        }
        authService.changePassword(userDetails.getUsername(), request);
        return ResponseEntity.ok(ApiResponse.<Void>builder().success(true).message("Password changed successfully").build());
    }

    @GetMapping("/sessions")
    @com.webliix.security.annotation.RequirePermission(anyOf = {"DASHBOARD_VIEW", "EMPLOYEE_PORTAL_ACCESS", "CLIENT_PORTAL_ACCESS"})
    public ResponseEntity<ApiResponse<java.util.List<UserSessionResponse>>> getActiveSessions(
            Authentication auth,
            HttpServletRequest servletRequest
    ) {
        var user = resolveAuthenticatedUser(auth);
        String currentSessionId = servletRequest != null ? (String) servletRequest.getAttribute("CURRENT_SESSION_ID") : null;
        var sessions = userSessionService.getActiveSessions(user.getId(), currentSessionId);
        return ResponseEntity.ok(ApiResponse.<java.util.List<UserSessionResponse>>builder()
                .success(true)
                .message("Active sessions fetched")
                .data(sessions)
                .build());
    }

    @DeleteMapping("/sessions/{id:[0-9]+}")
    @com.webliix.security.annotation.RequirePermission(anyOf = {"DASHBOARD_VIEW", "EMPLOYEE_PORTAL_ACCESS", "CLIENT_PORTAL_ACCESS"})
    public ResponseEntity<ApiResponse<Void>> revokeSession(
            @PathVariable Long id,
            Authentication auth
    ) {
        var user = resolveAuthenticatedUser(auth);
        userSessionService.revokeSession(user.getId(), id);
        return ResponseEntity.ok(ApiResponse.<Void>builder()
                .success(true)
                .message("Session terminated successfully")
                .build());
    }

    @DeleteMapping("/sessions/others")
    @com.webliix.security.annotation.RequirePermission(anyOf = {"DASHBOARD_VIEW", "EMPLOYEE_PORTAL_ACCESS", "CLIENT_PORTAL_ACCESS"})
    public ResponseEntity<ApiResponse<Integer>> revokeOtherSessions(
            Authentication auth,
            HttpServletRequest servletRequest
    ) {
        var user = resolveAuthenticatedUser(auth);
        String currentSessionId = servletRequest != null ? (String) servletRequest.getAttribute("CURRENT_SESSION_ID") : null;
        int revoked = userSessionService.revokeOtherSessions(user.getId(), currentSessionId);
        return ResponseEntity.ok(ApiResponse.<Integer>builder()
                .success(true)
                .message("Terminated " + revoked + " other active session(s)")
                .data(revoked)
                .build());
    }

    @GetMapping("/login-activity")
    @com.webliix.security.annotation.RequirePermission(anyOf = {"DASHBOARD_VIEW", "EMPLOYEE_PORTAL_ACCESS", "CLIENT_PORTAL_ACCESS"})
    public ResponseEntity<ApiResponse<java.util.List<LoginActivityResponse>>> getLoginActivity(Authentication auth) {
        var user = resolveAuthenticatedUser(auth);
        var activity = userSessionService.getRecentLoginActivity(user.getId());
        return ResponseEntity.ok(ApiResponse.<java.util.List<LoginActivityResponse>>builder()
                .success(true)
                .message("Login activity fetched")
                .data(activity)
                .build());
    }

    private com.webliix.security.entity.User resolveAuthenticatedUser(Authentication auth) {
        if (auth == null || !auth.isAuthenticated() || auth.getName() == null) {
            throw new org.springframework.security.access.AccessDeniedException("Unauthenticated");
        }
        return userRepository.findByEmail(auth.getName().trim().toLowerCase())
                .orElseThrow(() -> new com.webliix.shared.exceptions.ResourceNotFoundException("User not found"));
    }
}
