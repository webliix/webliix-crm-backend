package com.webliix.finance.dto;

import com.webliix.finance.enums.InvoiceStatus;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Data
public class InvoiceResponse {
    private Long id;
    private String invoiceNumber;
    private Long customerId;
    private String customerName;
    private String customerCompanyName;
    private String customerEmail;
    private String customerPhone;
    private String customerAddress;
    private String customerGstNumber;
    private String customerCountry;
    private Long projectId;
    private String projectName;
    private String projectCode;
    private String projectDescription;
    private String projectStatus;
    private String projectBillingType;
    private BigDecimal projectBudget;
    private LocalDate projectStartDate;
    private LocalDate projectExpectedEndDate;
    private String currency;
    private BigDecimal exchangeRateToInr;
    private BigDecimal inrTotalAmount;
    private BigDecimal inrPaidAmount;
    private BigDecimal inrPendingAmount;
    private LocalDate exchangeRateDate;
    private String exchangeRateSource;
    private LocalDate issueDate;
    private LocalDate dueDate;
    private BigDecimal subtotal;
    private BigDecimal taxAmount;
    private BigDecimal discountAmount;
    private BigDecimal totalAmount;
    private BigDecimal paidAmount;
    private BigDecimal pendingAmount;
    private InvoiceStatus status;
    private String transactionReference;
    private String paymentMethod;
    private LocalDate paidDate;
    private String notes;
    private List<InvoiceItemResponse> items;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
