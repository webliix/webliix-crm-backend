package com.webliix.settings.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.webliix.settings.dto.HeroConfigDto;
import com.webliix.settings.dto.HeroConfigDto.SolutionTabDto;
import com.webliix.settings.entity.SystemSetting;
import com.webliix.settings.repository.SystemSettingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class HeroConfigService {

    public static final String HERO_SETTING_KEY = "public.homepage.hero";

    private final SystemSettingRepository systemSettingRepository;
    private final SettingsCacheService settingsCacheService;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public HeroConfigDto getHeroConfig() {
        HeroConfigDto defaults = buildDefaultHeroConfig();
        return systemSettingRepository.findBySettingKey(HERO_SETTING_KEY)
                .map(setting -> mergeWithDefaults(setting.getSettingValue(), defaults))
                .orElse(defaults);
    }

    @Transactional
    public HeroConfigDto updateHeroConfig(HeroConfigDto request) {
        HeroConfigDto defaults = buildDefaultHeroConfig();
        HeroConfigDto sanitized = sanitizeAndMerge(request, defaults);

        try {
            String json = objectMapper.writeValueAsString(sanitized);
            SystemSetting setting = systemSettingRepository.findBySettingKey(HERO_SETTING_KEY)
                    .orElseGet(() -> SystemSetting.builder()
                            .settingKey(HERO_SETTING_KEY)
                            .settingGroup("WEBSITE")
                            .dataType("JSON")
                            .description("Configurable public homepage hero section script, design, CTA and background")
                            .editable(true)
                            .createdAt(LocalDateTime.now())
                            .build());
            setting.setSettingValue(json);
            setting.setSettingGroup("WEBSITE");
            setting.setDataType("JSON");
            setting.setUpdatedAt(LocalDateTime.now());
            systemSettingRepository.save(setting);
            settingsCacheService.reloadCache();
            return sanitized;
        } catch (Exception ex) {
            log.error("Failed to save public hero configuration: {}", ex.getMessage());
            throw new IllegalStateException("Failed to persist hero configuration", ex);
        }
    }

    @Transactional
    public HeroConfigDto resetHeroConfig() {
        HeroConfigDto defaults = buildDefaultHeroConfig();
        return updateHeroConfig(defaults);
    }

    private HeroConfigDto mergeWithDefaults(String json, HeroConfigDto defaults) {
        if (json == null || json.isBlank()) {
            return defaults;
        }
        try {
            HeroConfigDto parsed = objectMapper.readValue(json, HeroConfigDto.class);
            return sanitizeAndMerge(parsed, defaults);
        } catch (Exception ex) {
            log.warn("Could not parse {} JSON, using defaults: {}", HERO_SETTING_KEY, ex.getMessage());
            return defaults;
        }
    }

    private HeroConfigDto sanitizeAndMerge(HeroConfigDto incoming, HeroConfigDto defaults) {
        if (incoming == null) return defaults;

        Integer overlayOpacity = incoming.getBackgroundOverlayOpacity() != null
                ? Math.max(0, Math.min(95, incoming.getBackgroundOverlayOpacity()))
                : defaults.getBackgroundOverlayOpacity();

        return HeroConfigDto.builder()
                .eyebrowText(nonBlankOrDefault(incoming.getEyebrowText(), defaults.getEyebrowText()))
                .headlinePrimary(nonBlankOrDefault(incoming.getHeadlinePrimary(), defaults.getHeadlinePrimary()))
                .headlineHighlight(incoming.getHeadlineHighlight() != null ? incoming.getHeadlineHighlight() : defaults.getHeadlineHighlight())
                .enableRotatingPhrases(incoming.getEnableRotatingPhrases() != null ? incoming.getEnableRotatingPhrases() : defaults.getEnableRotatingPhrases())
                .rotatingPhrases(nonEmptyListOrDefault(incoming.getRotatingPhrases(), defaults.getRotatingPhrases()))
                .subheadline(nonBlankOrDefault(incoming.getSubheadline(), defaults.getSubheadline()))
                .proofItems(nonEmptyListOrDefault(incoming.getProofItems(), defaults.getProofItems()))
                .primaryCtaText(nonBlankOrDefault(incoming.getPrimaryCtaText(), defaults.getPrimaryCtaText()))
                .primaryCtaUrl(nonBlankOrDefault(incoming.getPrimaryCtaUrl(), defaults.getPrimaryCtaUrl()))
                .primaryCtaVisible(incoming.getPrimaryCtaVisible() != null ? incoming.getPrimaryCtaVisible() : defaults.getPrimaryCtaVisible())
                .secondaryCtaText(nonBlankOrDefault(incoming.getSecondaryCtaText(), defaults.getSecondaryCtaText()))
                .secondaryCtaUrl(nonBlankOrDefault(incoming.getSecondaryCtaUrl(), defaults.getSecondaryCtaUrl()))
                .secondaryCtaVisible(incoming.getSecondaryCtaVisible() != null ? incoming.getSecondaryCtaVisible() : defaults.getSecondaryCtaVisible())
                .showSolutionStudio(incoming.getShowSolutionStudio() != null ? incoming.getShowSolutionStudio() : defaults.getShowSolutionStudio())
                .solutionCardEyebrow(nonBlankOrDefault(incoming.getSolutionCardEyebrow(), defaults.getSolutionCardEyebrow()))
                .solutionCardTitle(nonBlankOrDefault(incoming.getSolutionCardTitle(), defaults.getSolutionCardTitle()))
                .solutionCardStatusLabel(nonBlankOrDefault(incoming.getSolutionCardStatusLabel(), defaults.getSolutionCardStatusLabel()))
                .teamBadgeTitle(nonBlankOrDefault(incoming.getTeamBadgeTitle(), defaults.getTeamBadgeTitle()))
                .teamBadgeSubtitle(nonBlankOrDefault(incoming.getTeamBadgeSubtitle(), defaults.getTeamBadgeSubtitle()))
                .solutionTabs(incoming.getSolutionTabs() != null && !incoming.getSolutionTabs().isEmpty()
                        ? incoming.getSolutionTabs()
                        : defaults.getSolutionTabs())
                .showBottomTicker(incoming.getShowBottomTicker() != null ? incoming.getShowBottomTicker() : defaults.getShowBottomTicker())
                .bottomBarLabel(nonBlankOrDefault(incoming.getBottomBarLabel(), defaults.getBottomBarLabel()))
                .bottomBarTags(nonEmptyListOrDefault(incoming.getBottomBarTags(), defaults.getBottomBarTags()))
                .ownershipText(nonBlankOrDefault(incoming.getOwnershipText(), defaults.getOwnershipText()))
                .layout(oneOf(incoming.getLayout(), List.of("split", "centered"), defaults.getLayout()))
                .textAlign(oneOf(incoming.getTextAlign(), List.of("left", "center"), defaults.getTextAlign()))
                .headlineSize(oneOf(incoming.getHeadlineSize(), List.of("compact", "standard", "display"), defaults.getHeadlineSize()))
                .minHeight(oneOf(incoming.getMinHeight(), List.of("screen", "relaxed", "compact"), defaults.getMinHeight()))
                .backgroundType(oneOf(incoming.getBackgroundType(), List.of("theme", "solid", "image"), defaults.getBackgroundType()))
                .backgroundColor(incoming.getBackgroundColor() != null ? incoming.getBackgroundColor().trim() : defaults.getBackgroundColor())
                .accentColor(incoming.getAccentColor() != null ? incoming.getAccentColor().trim() : defaults.getAccentColor())
                .textColor(incoming.getTextColor() != null ? incoming.getTextColor().trim() : defaults.getTextColor())
                .mutedTextColor(incoming.getMutedTextColor() != null ? incoming.getMutedTextColor().trim() : defaults.getMutedTextColor())
                .backgroundImageUrl(incoming.getBackgroundImageUrl() != null ? incoming.getBackgroundImageUrl().trim() : "")
                .backgroundImageAlt(incoming.getBackgroundImageAlt() != null ? incoming.getBackgroundImageAlt().trim() : defaults.getBackgroundImageAlt())
                .backgroundPosition(oneOf(incoming.getBackgroundPosition(), List.of("center", "top", "bottom"), defaults.getBackgroundPosition()))
                .backgroundOverlayColor(nonBlankOrDefault(incoming.getBackgroundOverlayColor(), defaults.getBackgroundOverlayColor()))
                .backgroundOverlayOpacity(overlayOpacity)
                .showGridPattern(incoming.getShowGridPattern() != null ? incoming.getShowGridPattern() : defaults.getShowGridPattern())
                .build();
    }

    private String nonBlankOrDefault(String value, String fallback) {
        return (value != null && !value.isBlank()) ? value.trim() : fallback;
    }

    private List<String> nonEmptyListOrDefault(List<String> list, List<String> fallback) {
        if (list == null) return fallback;
        List<String> cleaned = list.stream()
                .filter(item -> item != null && !item.isBlank())
                .map(String::trim)
                .toList();
        return cleaned.isEmpty() ? fallback : cleaned;
    }

    private String oneOf(String value, List<String> allowed, String fallback) {
        if (value == null) return fallback;
        String norm = value.trim().toLowerCase();
        return allowed.contains(norm) ? norm : fallback;
    }

    public HeroConfigDto buildDefaultHeroConfig() {
        return HeroConfigDto.builder()
                .eyebrowText("Your technology partner, from idea to launch")
                .headlinePrimary("Your idea. Expertly built.")
                .headlineHighlight("Ready to grow.")
                .enableRotatingPhrases(false)
                .rotatingPhrases(List.of(
                        "Business Websites",
                        "Shopify Stores",
                        "Custom Web Apps",
                        "Mobile Apps"
                ))
                .subheadline("We design and build websites, apps, and digital experiences with care. From the first sketch to continuous support, we make the process clear, dependable, and enjoyable.")
                .proofItems(List.of(
                        "Free discovery call",
                        "Clear scope and pricing",
                        "Friendly expert support"
                ))
                .primaryCtaText("Discuss your project")
                .primaryCtaUrl("/contact")
                .primaryCtaVisible(true)
                .secondaryCtaText("See what we build")
                .secondaryCtaUrl("/portfolio")
                .secondaryCtaVisible(true)
                .showSolutionStudio(true)
                .solutionCardEyebrow("Solution Studio")
                .solutionCardTitle("How can we help you?")
                .solutionCardStatusLabel("Online")
                .teamBadgeTitle("One expert team")
                .teamBadgeSubtitle("With you from start to finish")
                .solutionTabs(List.of(
                        SolutionTabDto.builder()
                                .key("product")
                                .label("New product")
                                .kicker("Web & mobile products")
                                .title("Bring a new digital product to life.")
                                .stack(List.of("Product strategy", "UX design", "Development"))
                                .progress(84)
                                .stat("24h")
                                .statLabel("to hear from our team")
                                .build(),
                        SolutionTabDto.builder()
                                .key("commerce")
                                .label("Online store")
                                .kicker("E-commerce experiences")
                                .title("Create a store customers enjoy using.")
                                .stack(List.of("Store design", "Shopify", "Payments"))
                                .progress(92)
                                .stat("100%")
                                .statLabel("focused on your goals")
                                .build(),
                        SolutionTabDto.builder()
                                .key("scale")
                                .label("Improve existing")
                                .kicker("Website & software upgrades")
                                .title("Make your current platform work better.")
                                .stack(List.of("UX audit", "Performance", "Conversion"))
                                .progress(78)
                                .stat("3x")
                                .statLabel("faster page loads")
                                .build()
                ))
                .showBottomTicker(true)
                .bottomBarLabel("Digital experiences for:")
                .bottomBarTags(List.of("STARTUPS", "COMMERCE", "SERVICE BRANDS", "OPERATIONS"))
                .ownershipText("100% Code & Domain Ownership")
                .layout("split")
                .textAlign("left")
                .headlineSize("standard")
                .minHeight("screen")
                .backgroundType("theme")
                .backgroundColor("")
                .accentColor("")
                .textColor("")
                .mutedTextColor("")
                .backgroundImageUrl("")
                .backgroundImageAlt("Webliix homepage hero backdrop")
                .backgroundPosition("center")
                .backgroundOverlayColor("#07111F")
                .backgroundOverlayOpacity(65)
                .showGridPattern(true)
                .build();
    }
}
