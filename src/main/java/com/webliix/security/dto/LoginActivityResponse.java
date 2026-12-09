package com.webliix.security.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LoginActivityResponse {
    private Long id;
    private String accountName;
    private String action;
    private String status;
    private String ipAddress;
    private String userAgent;
    private String browser;
    private String device;
    private LocalDateTime timestamp;
}
