package com.webliix.settings.controller;

import com.webliix.settings.dto.HeroConfigDto;
import com.webliix.settings.service.HeroConfigService;
import com.webliix.shared.response.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/public/hero")
@RequiredArgsConstructor
public class PublicHeroController {

    private final HeroConfigService heroConfigService;

    @GetMapping
    public ResponseEntity<ApiResponse<HeroConfigDto>> getPublicHeroConfig() {
        return ResponseEntity.ok(ApiResponse.<HeroConfigDto>builder()
                .success(true)
                .message("Hero section loaded")
                .data(heroConfigService.getHeroConfig())
                .build());
    }
}
