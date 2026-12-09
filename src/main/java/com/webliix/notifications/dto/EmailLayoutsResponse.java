package com.webliix.notifications.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmailLayoutsResponse {
    private GlobalEmailLayoutDto globalLayout;
    private Map<String, GlobalEmailLayoutDto> categoryLayouts;
}
