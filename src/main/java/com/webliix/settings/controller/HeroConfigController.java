package com.webliix.settings.controller;

import com.webliix.blog.dto.BlogMediaResponse;
import com.webliix.blog.service.BlogMediaService;
import com.webliix.security.annotation.RequirePermission;
import com.webliix.settings.dto.HeroConfigDto;
import com.webliix.settings.service.HeroConfigService;
import com.webliix.shared.response.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/settings/hero")
@RequiredArgsConstructor
public class HeroConfigController {

    private final HeroConfigService heroConfigService;
    private final BlogMediaService blogMediaService;

    @GetMapping
    @RequirePermission(anyOf = {"SETTINGS_VIEW", "SETTINGS_MANAGE"})
    public ResponseEntity<ApiResponse<HeroConfigDto>> getHeroConfig() {
        return ResponseEntity.ok(ApiResponse.<HeroConfigDto>builder()
                .success(true)
                .message("Hero configuration fetched")
                .data(heroConfigService.getHeroConfig())
                .build());
    }

    @PutMapping
    @RequirePermission("SETTINGS_MANAGE")
    public ResponseEntity<ApiResponse<HeroConfigDto>> updateHeroConfig(@RequestBody HeroConfigDto request) {
        return ResponseEntity.ok(ApiResponse.<HeroConfigDto>builder()
                .success(true)
                .message("Public hero section updated successfully")
                .data(heroConfigService.updateHeroConfig(request))
                .build());
    }

    @PostMapping("/reset")
    @RequirePermission("SETTINGS_MANAGE")
    public ResponseEntity<ApiResponse<HeroConfigDto>> resetHeroConfig() {
        return ResponseEntity.ok(ApiResponse.<HeroConfigDto>builder()
                .success(true)
                .message("Public hero section reset to defaults")
                .data(heroConfigService.resetHeroConfig())
                .build());
    }

    @PostMapping("/upload-image")
    @RequirePermission("SETTINGS_MANAGE")
    public ResponseEntity<ApiResponse<BlogMediaResponse>> uploadHeroBackgroundImage(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "altText", required = false) String altText
    ) throws Exception {
        BlogMediaResponse uploaded = blogMediaService.uploadMedia(
                file,
                "hero",
                altText != null ? altText : "Homepage hero background",
                "Public Hero Background",
                null
        );
        return ResponseEntity.ok(ApiResponse.<BlogMediaResponse>builder()
                .success(true)
                .message("Hero background image uploaded successfully")
                .data(uploaded)
                .build());
    }
}
