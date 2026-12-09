package com.webliix.security.jwt;

import com.webliix.audit.entity.AuditAction;
import com.webliix.audit.entity.AuditModule;
import com.webliix.audit.service.AuditService;
import com.webliix.security.service.CustomUserDetailsService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final CustomUserDetailsService userDetailsService;
    private final AuditService auditService;
    private final com.webliix.security.service.UserSessionService userSessionService;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        final String authorizationHeader = request.getHeader("Authorization");

        final String token;
        final String username;

        if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        token = authorizationHeader.substring(7);

        try {
            username = jwtService.extractUsername(token);
        } catch (Exception ex) {
            SecurityContextHolder.clearContext();
            auditService.record(AuditAction.LOGIN, AuditModule.AUTH, null, null, null, null, "TOKEN_INVALID", request);
            filterChain.doFilter(request, response);
            return;
        }

        if (username != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            UserDetails userDetails = userDetailsService.loadUserByUsername(username);
            String sessionId = jwtService.extractSessionId(token);
            if (jwtService.isTokenValid(token, userDetails) && userSessionService.isSessionActive(sessionId)) {
                UsernamePasswordAuthenticationToken authenticationToken = new UsernamePasswordAuthenticationToken(
                        userDetails,
                        null,
                        userDetails.getAuthorities()
                );
                authenticationToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authenticationToken);
                if (sessionId != null && !sessionId.isBlank()) {
                    request.setAttribute("CURRENT_SESSION_ID", sessionId);
                    userSessionService.touchSession(sessionId, request);
                }
            } else {
                SecurityContextHolder.clearContext();
                auditService.recordForAccount(null, username, AuditAction.LOGIN, AuditModule.AUTH, "SESSION", sessionId, null, null, "TOKEN_INVALID", request);
            }
        }

        filterChain.doFilter(request, response);
    }
}
