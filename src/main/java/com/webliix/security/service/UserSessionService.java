package com.webliix.security.service;

import com.webliix.audit.entity.AuditAction;
import com.webliix.audit.entity.AuditLog;
import com.webliix.audit.repository.AuditLogRepository;
import com.webliix.security.dto.LoginActivityResponse;
import com.webliix.security.dto.UserSessionResponse;
import com.webliix.security.entity.User;
import com.webliix.security.entity.UserSession;
import com.webliix.security.repository.UserSessionRepository;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserSessionService {

    private final UserSessionRepository sessionRepository;
    private final AuditLogRepository auditLogRepository;

    @Value("${jwt.expiration:604800000}")
    private long jwtExpirationMs;

    @Transactional
    public UserSession createSession(User user, String portal, HttpServletRequest request) {
        String ua = request != null ? request.getHeader("User-Agent") : null;
        ParsedUserAgent parsed = parseUserAgent(ua);
        String ip = resolveIpAddress(request);
        String location = resolveLocation(request, ip);
        String resolvedPortal = (portal != null && !portal.isBlank()) ? portal.trim().toUpperCase() : resolvePortalFromHeader(request);

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expires = now.plus(Duration.ofMillis(Math.max(jwtExpirationMs, 3_600_000L)));

        UserSession session = UserSession.builder()
                .sessionId(UUID.randomUUID().toString())
                .userId(user.getId())
                .userEmail(user.getEmail())
                .portal(resolvedPortal)
                .deviceName(parsed.device())
                .browser(parsed.browser())
                .os(parsed.os())
                .ipAddress(ip)
                .location(location)
                .userAgent(ua != null && ua.length() > 500 ? ua.substring(0, 500) : ua)
                .loginAt(now)
                .lastActiveAt(now)
                .expiresAt(expires)
                .revoked(false)
                .build();

        return sessionRepository.save(session);
    }

    @Transactional(readOnly = true)
    public boolean isSessionActive(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return true; // Legacy tokens without sid claim remain valid until tokenVersion changes
        }
        return sessionRepository.findBySessionId(sessionId)
                .map(s -> !Boolean.TRUE.equals(s.getRevoked())
                        && (s.getExpiresAt() == null || s.getExpiresAt().isAfter(LocalDateTime.now())))
                .orElse(false);
    }

    @Transactional
    public void touchSession(String sessionId, HttpServletRequest request) {
        if (sessionId == null || sessionId.isBlank()) return;
        try {
            sessionRepository.findBySessionId(sessionId).ifPresent(session -> {
                if (!Boolean.TRUE.equals(session.getRevoked())) {
                    LocalDateTime now = LocalDateTime.now();
                    if (session.getLastActiveAt() == null
                            || Duration.between(session.getLastActiveAt(), now).getSeconds() >= 60) {
                        session.setLastActiveAt(now);
                        String ip = resolveIpAddress(request);
                        if (ip != null && !ip.isBlank() && !"Unknown".equalsIgnoreCase(ip)) {
                            session.setIpAddress(ip);
                            String loc = resolveLocation(request, ip);
                            if (loc != null && !loc.isBlank()) {
                                session.setLocation(loc);
                            }
                        }
                        sessionRepository.save(session);
                    }
                }
            });
        } catch (Exception ex) {
            log.debug("Failed to touch session {}: {}", sessionId, ex.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public List<UserSessionResponse> getActiveSessions(Long userId, String currentSessionId) {
        return sessionRepository.findByUserIdAndRevokedFalseOrderByLastActiveAtDesc(userId).stream()
                .filter(s -> s.getExpiresAt() == null || s.getExpiresAt().isAfter(LocalDateTime.now()))
                .map(s -> UserSessionResponse.builder()
                        .id(s.getId())
                        .sessionId(s.getSessionId())
                        .portal(s.getPortal())
                        .deviceName(s.getDeviceName())
                        .browser(s.getBrowser())
                        .os(s.getOs())
                        .ipAddress(s.getIpAddress())
                        .location(s.getLocation() != null && !s.getLocation().isBlank()
                                ? s.getLocation()
                                : formatFallbackLocation(s.getIpAddress()))
                        .loginAt(s.getLoginAt())
                        .lastActiveAt(s.getLastActiveAt())
                        .expiresAt(s.getExpiresAt())
                        .current(currentSessionId != null && currentSessionId.equals(s.getSessionId()))
                        .revoked(Boolean.TRUE.equals(s.getRevoked()))
                        .build())
                .toList();
    }

    @Transactional
    public void revokeSession(Long userId, Long sessionRowId) {
        UserSession session = sessionRepository.findById(sessionRowId)
                .orElseThrow(() -> new com.webliix.shared.exceptions.ResourceNotFoundException("Session not found"));
        if (!session.getUserId().equals(userId)) {
            throw new org.springframework.security.access.AccessDeniedException("Cannot revoke another user's session");
        }
        session.setRevoked(true);
        session.setRevokedAt(LocalDateTime.now());
        sessionRepository.save(session);
    }

    @Transactional
    public int revokeOtherSessions(Long userId, String currentSessionId) {
        List<UserSession> sessions = sessionRepository.findByUserIdAndRevokedFalseOrderByLastActiveAtDesc(userId);
        int count = 0;
        LocalDateTime now = LocalDateTime.now();
        for (UserSession s : sessions) {
            if (currentSessionId == null || !currentSessionId.equals(s.getSessionId())) {
                s.setRevoked(true);
                s.setRevokedAt(now);
                count++;
            }
        }
        if (count > 0) {
            sessionRepository.saveAll(sessions);
        }
        return count;
    }

    @Transactional
    public void revokeSessionBySessionId(Long userId, String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        sessionRepository.findBySessionId(sessionId).ifPresent(session -> {
            if (userId == null || session.getUserId().equals(userId)) {
                session.setRevoked(true);
                session.setRevokedAt(LocalDateTime.now());
                sessionRepository.save(session);
            }
        });
    }

    @Transactional(readOnly = true)
    public List<LoginActivityResponse> getRecentLoginActivity(Long userId) {
        List<AuditLog> logs = auditLogRepository.findTop25ByUserIdAndActionOrderByCreatedAtDesc(userId, AuditAction.LOGIN);
        return logs.stream().map(entry -> {
            ParsedUserAgent parsed = parseUserAgent(entry.getUserAgent());
            return LoginActivityResponse.builder()
                    .id(entry.getId())
                    .accountName(entry.getUsername())
                    .action(entry.getAction() != null ? entry.getAction().name() : "LOGIN")
                    .status(entry.getStatus())
                    .ipAddress(entry.getIpAddress())
                    .userAgent(entry.getUserAgent())
                    .browser(parsed.browser())
                    .device(parsed.device() + " (" + parsed.os() + ")")
                    .timestamp(entry.getCreatedAt())
                    .build();
        }).toList();
    }

    private String resolvePortalFromHeader(HttpServletRequest request) {
        if (request == null) return "CRM";
        String portalHeader = request.getHeader("X-Portal");
        if (portalHeader != null && !portalHeader.isBlank()) {
            return portalHeader.trim().toUpperCase();
        }
        String origin = request.getHeader("Origin");
        if (origin != null) {
            String low = origin.toLowerCase();
            if (low.contains("login.webliix") || low.contains("client")) return "CLIENT";
            if (low.contains("employee.")) return "EMPLOYEE";
        }
        return "CRM";
    }

    private String resolveIpAddress(HttpServletRequest request) {
        if (request == null) return "Unknown";
        String[] headerNames = {"CF-Connecting-IP", "True-Client-IP", "X-Forwarded-For", "X-Real-IP"};
        for (String h : headerNames) {
            String candidate = request.getHeader(h);
            if (candidate != null && !candidate.isBlank() && !"unknown".equalsIgnoreCase(candidate)) {
                if (candidate.contains(",")) {
                    candidate = candidate.split(",")[0].trim();
                }
                if (!candidate.isBlank()) {
                    return candidate;
                }
            }
        }
        String remote = request.getRemoteAddr();
        return (remote != null && !remote.isBlank()) ? remote : "Unknown";
    }

    private String resolveLocation(HttpServletRequest request, String ip) {
        if (request != null) {
            String city = firstNonBlank(
                    request.getHeader("CF-IPCity"),
                    request.getHeader("X-Vercel-IP-City"),
                    request.getHeader("X-Geo-City")
            );
            String region = firstNonBlank(
                    request.getHeader("CF-Region"),
                    request.getHeader("X-Vercel-IP-Country-Region")
            );
            String country = firstNonBlank(
                    request.getHeader("CF-IPCountry"),
                    request.getHeader("X-Vercel-IP-Country"),
                    request.getHeader("X-Geo-Country")
            );
            StringBuilder sb = new StringBuilder();
            if (city != null) sb.append(city);
            if (region != null && !region.equalsIgnoreCase(city)) {
                if (!sb.isEmpty()) sb.append(", ");
                sb.append(region);
            }
            if (country != null && !"XX".equalsIgnoreCase(country)) {
                if (!sb.isEmpty()) sb.append(", ");
                sb.append(country);
            }
            if (!sb.isEmpty()) {
                return sb.toString();
            }
        }
        return formatFallbackLocation(ip);
    }

    private String formatFallbackLocation(String ip) {
        if (ip == null || ip.isBlank() || "Unknown".equalsIgnoreCase(ip)) {
            return "Unknown Location";
        }
        if ("127.0.0.1".equals(ip) || "0:0:0:0:0:0:0:1".equals(ip) || "::1".equals(ip)
                || ip.startsWith("192.168.") || ip.startsWith("10.")) {
            return "Local Network";
        }
        return "Network (" + ip + ")";
    }

    private String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank() && !"unknown".equalsIgnoreCase(v)) {
                return v.trim();
            }
        }
        return null;
    }

    public record ParsedUserAgent(String device, String browser, String os) {}

    public static ParsedUserAgent parseUserAgent(String ua) {
        if (ua == null || ua.isBlank()) {
            return new ParsedUserAgent("API Client", "HTTP Client", "Unknown OS");
        }
        String lower = ua.toLowerCase();

        String os = "Unknown OS";
        if (lower.contains("windows")) os = "Windows";
        else if (lower.contains("iphone") || lower.contains("ipad") || lower.contains("ios")) os = "iOS";
        else if (lower.contains("android")) os = "Android";
        else if (lower.contains("mac os x") || lower.contains("macintosh")) os = "macOS";
        else if (lower.contains("linux")) os = "Linux";

        String device = "Desktop";
        if (lower.contains("iphone") || (lower.contains("mobile") && !lower.contains("ipad"))) {
            device = "Mobile Phone";
        } else if (lower.contains("ipad") || lower.contains("tablet")) {
            device = "Tablet";
        } else if (lower.contains("postman") || lower.contains("curl") || lower.contains("java")) {
            device = "API Client";
        }

        String browser = "Web Browser";
        if (lower.contains("edg/")) browser = "Microsoft Edge";
        else if (lower.contains("opr/") || lower.contains("opera")) browser = "Opera";
        else if (lower.contains("chrome/") && !lower.contains("edg/")) browser = "Google Chrome";
        else if (lower.contains("firefox/")) browser = "Mozilla Firefox";
        else if (lower.contains("safari/") && !lower.contains("chrome/")) browser = "Safari";
        else if (lower.contains("postman")) browser = "Postman";
        else if (lower.contains("curl")) browser = "cURL";

        return new ParsedUserAgent(device, browser, os);
    }
}
