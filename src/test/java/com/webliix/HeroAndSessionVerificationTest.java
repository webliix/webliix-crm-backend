package com.webliix;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.webliix.security.dto.UserSessionResponse;
import com.webliix.security.entity.User;
import com.webliix.security.entity.UserSession;
import com.webliix.security.repository.UserSessionRepository;
import com.webliix.security.service.UserSessionService;
import com.webliix.settings.dto.HeroConfigDto;
import com.webliix.settings.entity.SystemSetting;
import com.webliix.settings.repository.SystemSettingRepository;
import com.webliix.settings.service.HeroConfigService;
import com.webliix.settings.service.SettingsCacheService;
import com.webliix.audit.repository.AuditLogRepository;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class HeroAndSessionVerificationTest {

    @Test
    void heroConfigReturnsDefaultsAndPersistsUpdatesAndResets() {
        SystemSettingRepository repo = mock(SystemSettingRepository.class);
        SettingsCacheService cache = mock(SettingsCacheService.class);
        ObjectMapper mapper = new ObjectMapper();
        when(repo.findBySettingKey(HeroConfigService.HERO_SETTING_KEY)).thenReturn(Optional.empty());
        when(repo.save(any(SystemSetting.class))).thenAnswer(inv -> inv.getArgument(0));

        HeroConfigService service = new HeroConfigService(repo, cache, mapper);

        HeroConfigDto defaults = service.getHeroConfig();
        assertEquals("Your idea. Expertly built.", defaults.getHeadlinePrimary());
        assertTrue(Boolean.TRUE.equals(defaults.getPrimaryCtaVisible()));
        assertEquals("split", defaults.getLayout());

        HeroConfigDto updateReq = HeroConfigDto.builder()
                .headlinePrimary("Launch Faster With Webliix.")
                .headlineHighlight("Built for Scale.")
                .backgroundType("image")
                .backgroundImageUrl("https://cdn.example.com/hero.jpg")
                .backgroundOverlayOpacity(75)
                .layout("centered")
                .enableRotatingPhrases(true)
                .rotatingPhrases(List.of("Web Apps", "SaaS Portals"))
                .build();

        HeroConfigDto saved = service.updateHeroConfig(updateReq);
        assertEquals("Launch Faster With Webliix.", saved.getHeadlinePrimary());
        assertEquals("image", saved.getBackgroundType());
        assertEquals("https://cdn.example.com/hero.jpg", saved.getBackgroundImageUrl());
        assertEquals(75, saved.getBackgroundOverlayOpacity());
        assertEquals("centered", saved.getLayout());
        assertEquals(List.of("Web Apps", "SaaS Portals"), saved.getRotatingPhrases());
        verify(cache, times(1)).reloadCache();

        HeroConfigDto reset = service.resetHeroConfig();
        assertEquals("Your idea. Expertly built.", reset.getHeadlinePrimary());
        assertEquals("split", reset.getLayout());
        verify(cache, times(2)).reloadCache();
    }

    @Test
    void userSessionResolvesLocationRejectsMissingOrRevokedSidAndMarksCurrent() {
        UserSessionRepository sessionRepo = mock(UserSessionRepository.class);
        AuditLogRepository auditRepo = mock(AuditLogRepository.class);
        UserSessionService service = new UserSessionService(sessionRepo, auditRepo);

        when(sessionRepo.save(any(UserSession.class))).thenAnswer(inv -> {
            UserSession s = inv.getArgument(0);
            s.setId(42L);
            return s;
        });

        User user = User.builder().id(9L).email("client@example.com").build();
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.addHeader("CF-Connecting-IP", "203.0.113.45");
        req.addHeader("CF-IPCity", "Bengaluru");
        req.addHeader("CF-IPCountry", "IN");
        req.addHeader("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/126.0.0.0 Safari/537.36");

        UserSession created = service.createSession(user, "CLIENT", req);
        assertEquals("203.0.113.45", created.getIpAddress());
        assertEquals("Bengaluru, IN", created.getLocation());
        assertEquals("CLIENT", created.getPortal());
        assertEquals("Google Chrome", created.getBrowser());

        // Missing sid row in DB must NOT be treated as active
        when(sessionRepo.findBySessionId("deleted-sid")).thenReturn(Optional.empty());
        assertFalse(service.isSessionActive("deleted-sid"));

        // Revoked sid must return false
        created.setRevoked(true);
        when(sessionRepo.findBySessionId(created.getSessionId())).thenReturn(Optional.of(created));
        assertFalse(service.isSessionActive(created.getSessionId()));

        // Active session with matching currentSessionId shows current=true and location
        created.setRevoked(false);
        created.setExpiresAt(LocalDateTime.now().plusHours(2));
        when(sessionRepo.findByUserIdAndRevokedFalseOrderByLastActiveAtDesc(9L)).thenReturn(List.of(created));

        List<UserSessionResponse> active = service.getActiveSessions(9L, created.getSessionId());
        assertEquals(1, active.size());
        assertTrue(active.get(0).isCurrent());
        assertEquals("Bengaluru, IN", active.get(0).getLocation());
    }
}
