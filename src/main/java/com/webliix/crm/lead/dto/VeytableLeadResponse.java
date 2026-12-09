package com.webliix.crm.lead.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VeytableLeadResponse {
    private Long leadId;
    private String restaurantName;
    private String contactPerson;
    private String email;
    private String phone;
    private String message;
    private String status;
    private Boolean emailSent;
    private LocalDateTime createdAt;
}
