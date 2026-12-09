package com.webliix.audit.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.webliix.audit.dto.AuditDashboardResponse;
import com.webliix.audit.dto.AuditLogResponse;
import com.webliix.audit.dto.AuditSearchRequest;
import com.webliix.audit.dto.UserActivityResponse;
import com.webliix.audit.entity.AuditAction;
import com.webliix.audit.entity.AuditLog;
import com.webliix.audit.entity.AuditModule;
import com.webliix.audit.repository.AuditLogRepository;
import com.webliix.security.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditLogRepository auditLogRepository;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;

    public AuditLog record(AuditAction action,
                           AuditModule module,
                           String entityType,
                           String entityId,
                           Object oldValue,
                           Object newValue,
                           String status,
                           HttpServletRequest request) {

        String principalEmail = resolveUsername(request);
        Long userId = resolveUserId(principalEmail);
        String displayAccountName = resolveAccountDisplayName(userId, principalEmail, request);

        AuditLog auditLog = AuditLog.builder()
                .userId(userId)
                .username(displayAccountName)
                .action(action)
                .module(module)
                .entityType(entityType)
                .entityId(entityId)
                .oldValue(toJson(oldValue))
                .newValue(toJson(newValue))
                .ipAddress(resolveIpAddress(request))
                .userAgent(request != null ? request.getHeader("User-Agent") : null)
                .status(status)
                .createdAt(LocalDateTime.now())
                .build();

        return auditLogRepository.save(auditLog);
    }

    public AuditLog recordForAccount(Long explicitUserId,
                                     String accountIdentifier,
                                     AuditAction action,
                                     AuditModule module,
                                     String entityType,
                                     String entityId,
                                     Object oldValue,
                                     Object newValue,
                                     String status,
                                     HttpServletRequest request) {

        Long resolvedUserId = explicitUserId != null ? explicitUserId : resolveUserId(accountIdentifier);
        String displayAccountName = resolveAccountDisplayName(resolvedUserId, accountIdentifier, request);

        AuditLog auditLog = AuditLog.builder()
                .userId(resolvedUserId)
                .username(displayAccountName)
                .action(action)
                .module(module)
                .entityType(entityType)
                .entityId(entityId)
                .oldValue(toJson(oldValue))
                .newValue(toJson(newValue))
                .ipAddress(resolveIpAddress(request))
                .userAgent(request != null ? request.getHeader("User-Agent") : null)
                .status(status)
                .createdAt(LocalDateTime.now())
                .build();

        return auditLogRepository.save(auditLog);
    }

    public Page<AuditLogResponse> search(AuditSearchRequest request) {
        Pageable pageable = PageRequest.of(
                Math.max(0, Objects.requireNonNullElse(request.getPage(), 0)),
                Math.max(1, Objects.requireNonNullElse(request.getSize(), 25)),
                org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "createdAt")
        );
        Specification<AuditLog> specification = buildSpecification(request);
        return auditLogRepository.findAll(specification, pageable).map(this::mapToResponse);
    }

    public List<UserActivityResponse> getUserActivity(Long userId) {
        return auditLogRepository.findTop100ByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(log -> UserActivityResponse.builder()
                        .action(log.getAction().name())
                        .module(log.getModule().name())
                        .entityId(log.getEntityId())
                        .time(log.getCreatedAt())
                        .build())
                .toList();
    }

    public AuditDashboardResponse getDashboard() {
        LocalDateTime startOfDay = LocalDate.now().atStartOfDay();
        LocalDateTime startOfTomorrow = startOfDay.plusDays(1);

        long todayActivities = auditLogRepository.countByCreatedAtBetween(startOfDay, startOfTomorrow);
        long failedActivities = auditLogRepository.countByStatusIgnoreCaseAndCreatedAtBetween("FAILED", startOfDay, startOfTomorrow);
        long loginsToday = auditLogRepository.countByActionAndCreatedAtBetween(AuditAction.LOGIN, startOfDay, startOfTomorrow);
        long exportsToday = auditLogRepository.countByActionAndCreatedAtBetween(AuditAction.EXPORT, startOfDay, startOfTomorrow);

        return AuditDashboardResponse.builder()
                .todayActivities(todayActivities)
                .failedActivities(failedActivities)
                .loginsToday(loginsToday)
                .exportsToday(exportsToday)
                .build();
    }

    public void deleteLogsOlderThanDays(int days) {
        auditLogRepository.deleteByCreatedAtBefore(LocalDateTime.now().minusDays(days));
    }

    public void deleteLog(Long id) {
        auditLogRepository.deleteById(id);
    }

    public void deleteLogs(List<Long> ids) {
        if (ids != null && !ids.isEmpty()) {
            auditLogRepository.deleteAllById(ids);
        }
    }

    public void clearLogs(Integer olderThanDays) {
        if (olderThanDays != null && olderThanDays > 0) {
            auditLogRepository.deleteByCreatedAtBefore(LocalDateTime.now().minusDays(olderThanDays));
        } else {
            auditLogRepository.deleteAll();
        }
    }

    private String resolveUsername(HttpServletRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated() && authentication.getName() != null) {
            String name = authentication.getName();
            if (!"anonymousUser".equalsIgnoreCase(name)) {
                return name;
            }
        }
        if (request != null && request.getUserPrincipal() != null) {
            String pName = request.getUserPrincipal().getName();
            if (StringUtils.hasText(pName) && !"anonymousUser".equalsIgnoreCase(pName)) {
                return pName;
            }
        }
        return null;
    }

    private String resolveAccountDisplayName(Long userId, String identifier, HttpServletRequest request) {
        com.webliix.security.entity.User user = null;
        if (userId != null) {
            user = userRepository.findById(userId).orElse(null);
        }
        if (user == null && StringUtils.hasText(identifier) && !"anonymous".equalsIgnoreCase(identifier)) {
            user = userRepository.findByEmail(identifier.trim().toLowerCase()).orElse(null);
        }
        if (user != null) {
            String fullName = ((user.getFirstName() != null ? user.getFirstName().trim() : "")
                    + " " + (user.getLastName() != null ? user.getLastName().trim() : "")).trim();
            if (StringUtils.hasText(fullName)) {
                return user.getEmail() != null ? fullName + " (" + user.getEmail() + ")" : fullName;
            }
            if (StringUtils.hasText(user.getEmail())) {
                return user.getEmail();
            }
        }
        if (StringUtils.hasText(identifier) && !"anonymous".equalsIgnoreCase(identifier) && !"anonymousUser".equalsIgnoreCase(identifier)) {
            return identifier.trim();
        }
        if (request != null && request.getRequestURI() != null && request.getRequestURI().contains("/public")) {
            return "Public Portal Visitor";
        }
        return "System";
    }

    private String resolveIpAddress(HttpServletRequest request) {
        if (request == null) return null;
        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isBlank() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("X-Real-IP");
        }
        if (ip == null || ip.isBlank() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getRemoteAddr();
        } else if (ip.contains(",")) {
            ip = ip.split(",")[0].trim();
        }
        return ip;
    }

    private Long resolveUserId(String username) {
        if (!StringUtils.hasText(username) || "anonymous".equalsIgnoreCase(username)) {
            return null;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof com.webliix.security.model.WebliixPrincipal principal) {
            return principal.getUserId();
        }
        return userRepository.findByEmail(username.trim().toLowerCase())
                .map(user -> user.getId())
                .orElse(null);
    }

    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writer().withDefaultPrettyPrinter().writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            return String.valueOf(value);
        }
    }

    private AuditLogResponse mapToResponse(AuditLog auditLog) {
        String displayUsername = auditLog.getUsername();
        if (!StringUtils.hasText(displayUsername) || "anonymous".equalsIgnoreCase(displayUsername) || !displayUsername.contains("(")) {
            String resolved = resolveAccountDisplayName(auditLog.getUserId(), displayUsername, null);
            if (!"System".equals(resolved)) {
                displayUsername = resolved;
            }
        }
        return AuditLogResponse.builder()
                .id(auditLog.getId())
                .userId(auditLog.getUserId())
                .username(displayUsername)
                .action(auditLog.getAction())
                .module(auditLog.getModule())
                .entityType(auditLog.getEntityType())
                .entityId(auditLog.getEntityId())
                .oldValue(auditLog.getOldValue())
                .newValue(auditLog.getNewValue())
                .ipAddress(auditLog.getIpAddress())
                .userAgent(auditLog.getUserAgent())
                .status(auditLog.getStatus())
                .createdAt(auditLog.getCreatedAt())
                .build();
    }

    private Specification<AuditLog> buildSpecification(AuditSearchRequest request) {
        return (root, query, criteriaBuilder) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (StringUtils.hasText(request.getModule())) {
                try {
                    predicates.add(criteriaBuilder.equal(root.get("module"), AuditModule.valueOf(request.getModule().toUpperCase())));
                } catch (IllegalArgumentException ignored) {
                }
            }
            if (StringUtils.hasText(request.getAction())) {
                try {
                    predicates.add(criteriaBuilder.equal(root.get("action"), AuditAction.valueOf(request.getAction().toUpperCase())));
                } catch (IllegalArgumentException ignored) {
                }
            }
            if (request.getUserId() != null) {
                predicates.add(criteriaBuilder.equal(root.get("userId"), request.getUserId()));
            }
            if (StringUtils.hasText(request.getStatus())) {
                predicates.add(criteriaBuilder.equal(criteriaBuilder.lower(root.get("status")), request.getStatus().toLowerCase()));
            }
            if (StringUtils.hasText(request.getEntityType())) {
                predicates.add(criteriaBuilder.equal(root.get("entityType"), request.getEntityType()));
            }
            if (StringUtils.hasText(request.getEntityId())) {
                predicates.add(criteriaBuilder.equal(root.get("entityId"), request.getEntityId()));
            }
            if (StringUtils.hasText(request.getKeyword())) {
                String kw = "%" + request.getKeyword().trim().toLowerCase() + "%";
                predicates.add(criteriaBuilder.or(
                        criteriaBuilder.like(criteriaBuilder.lower(root.get("username")), kw),
                        criteriaBuilder.like(criteriaBuilder.lower(root.get("entityType")), kw),
                        criteriaBuilder.like(criteriaBuilder.lower(root.get("entityId")), kw),
                        criteriaBuilder.like(criteriaBuilder.lower(root.get("ipAddress")), kw),
                        criteriaBuilder.like(criteriaBuilder.lower(root.get("status")), kw)
                ));
            }

            return criteriaBuilder.and(predicates.toArray(new Predicate[0]));
        };
    }
}
