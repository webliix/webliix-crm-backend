package com.webliix.settings.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Editable public homepage hero configuration managed via CRM Settings.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HeroConfigDto {

    // --- Script & Copy ---
    private String eyebrowText;
    private String headlinePrimary;
    private String headlineHighlight;
    private Boolean enableRotatingPhrases;
    private List<String> rotatingPhrases;
    private String subheadline;
    private List<String> proofItems;

    // --- Call-To-Actions ---
    private String primaryCtaText;
    private String primaryCtaUrl;
    private Boolean primaryCtaVisible;
    private String secondaryCtaText;
    private String secondaryCtaUrl;
    private Boolean secondaryCtaVisible;

    // --- Interactive Solution Studio Card ---
    private Boolean showSolutionStudio;
    private String solutionCardEyebrow;
    private String solutionCardTitle;
    private String solutionCardStatusLabel;
    private String teamBadgeTitle;
    private String teamBadgeSubtitle;
    private List<SolutionTabDto> solutionTabs;

    // --- Bottom Strip ---
    private Boolean showBottomTicker;
    private String bottomBarLabel;
    private List<String> bottomBarTags;
    private String ownershipText;

    // --- Design, Layout & Background ---
    /** "split" | "centered" */
    private String layout;
    /** "left" | "center" */
    private String textAlign;
    /** "compact" | "standard" | "display" */
    private String headlineSize;
    /** "screen" | "relaxed" | "compact" */
    private String minHeight;
    /** "theme" | "solid" | "image" */
    private String backgroundType;
    private String backgroundColor;
    private String accentColor;
    private String textColor;
    private String mutedTextColor;
    private String backgroundImageUrl;
    private String backgroundImageAlt;
    /** "center" | "top" | "bottom" */
    private String backgroundPosition;
    private String backgroundOverlayColor;
    /** 0 - 95 */
    private Integer backgroundOverlayOpacity;
    private Boolean showGridPattern;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SolutionTabDto {
        private String key;
        private String label;
        private String kicker;
        private String title;
        private List<String> stack;
        private Integer progress;
        private String stat;
        private String statLabel;
    }
}
