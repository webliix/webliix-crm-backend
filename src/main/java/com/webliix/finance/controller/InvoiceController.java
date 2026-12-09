package com.webliix.finance.controller;

import com.webliix.finance.dto.CreateInvoiceRequest;
import com.webliix.finance.dto.InvoiceDashboardResponse;
import com.webliix.finance.dto.InvoiceResponse;
import com.webliix.finance.dto.InvoiceTemplateConfigDto;
import com.webliix.finance.payment.entity.Payment;
import com.webliix.finance.payment.repository.PaymentRepository;
import com.webliix.finance.service.CurrencyConversionService;
import com.webliix.finance.service.InvoiceService;
import com.webliix.finance.service.InvoiceTemplateService;
import com.webliix.security.annotation.RequirePermission;
import com.webliix.shared.response.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/invoices")
@RequiredArgsConstructor
public class InvoiceController {

    private final InvoiceService invoiceService;
    private final PaymentRepository paymentRepository;
    private final InvoiceTemplateService invoiceTemplateService;
    private final CurrencyConversionService currencyConversionService;

    @PostMapping
    @RequirePermission("INVOICES_CREATE")
    public ResponseEntity<ApiResponse<InvoiceResponse>> create(@RequestBody CreateInvoiceRequest req) {
        InvoiceResponse response = invoiceService.createInvoice(req);
        return ResponseEntity.ok(ApiResponse.<InvoiceResponse>builder().success(true).message("Invoice created successfully").data(response).build());
    }

    @GetMapping
    @RequirePermission("INVOICES_VIEW")
    public ResponseEntity<ApiResponse<Page<InvoiceResponse>>> list(
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Long customerId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<InvoiceResponse> result = invoiceService.getAllInvoices(projectId, customerId, pageable);
        return ResponseEntity.ok(ApiResponse.<Page<InvoiceResponse>>builder().success(true).message("Invoices fetched").data(result).build());
    }

    @GetMapping("/{id:[0-9]+}")
    @RequirePermission("INVOICES_VIEW")
    public ResponseEntity<ApiResponse<InvoiceResponse>> get(@PathVariable Long id) {
        InvoiceResponse response = invoiceService.getInvoice(id);
        return ResponseEntity.ok(ApiResponse.<InvoiceResponse>builder().success(true).message("Invoice fetched").data(response).build());
    }

    @PutMapping("/{id:[0-9]+}")
    @RequirePermission("INVOICES_EDIT")
    public ResponseEntity<ApiResponse<InvoiceResponse>> update(@PathVariable Long id, @RequestBody CreateInvoiceRequest req) {
        InvoiceResponse response = invoiceService.updateInvoice(id, req);
        return ResponseEntity.ok(ApiResponse.<InvoiceResponse>builder().success(true).message("Invoice updated").data(response).build());
    }

    @PatchMapping("/{id:[0-9]+}/currency")
    @RequirePermission("INVOICES_EDIT")
    public ResponseEntity<ApiResponse<InvoiceResponse>> updateCurrency(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body) {
        String currency = body.get("currency") != null ? String.valueOf(body.get("currency")) : "INR";
        BigDecimal rate = null;
        if (body.get("exchangeRateToInr") != null) {
            try {
                rate = new BigDecimal(String.valueOf(body.get("exchangeRateToInr")));
            } catch (NumberFormatException ignored) {}
        }
        InvoiceResponse response = invoiceService.updateInvoiceCurrency(id, currency, rate);
        return ResponseEntity.ok(ApiResponse.<InvoiceResponse>builder()
                .success(true)
                .message("Invoice currency updated")
                .data(response)
                .build());
    }

    @DeleteMapping("/{id:[0-9]+}")
    @RequirePermission("INVOICES_DELETE")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable Long id) {
        invoiceService.deleteInvoice(id);
        return ResponseEntity.ok(ApiResponse.<Void>builder().success(true).message("Invoice deleted").build());
    }

    @GetMapping("/search")
    @RequirePermission("INVOICES_VIEW")
    public ResponseEntity<ApiResponse<Page<InvoiceResponse>>> search(@RequestParam String keyword,
                                                                      @RequestParam(defaultValue = "0") int page,
                                                                      @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<InvoiceResponse> result = invoiceService.searchInvoices(keyword, pageable);
        return ResponseEntity.ok(ApiResponse.<Page<InvoiceResponse>>builder().success(true).message("Search results").data(result).build());
    }

    @GetMapping("/dashboard")
    @RequirePermission("INVOICES_VIEW")
    public ResponseEntity<ApiResponse<InvoiceDashboardResponse>> dashboard() {
        InvoiceDashboardResponse response = invoiceService.getDashboard();
        return ResponseEntity.ok(ApiResponse.<InvoiceDashboardResponse>builder().success(true).message("Invoice dashboard").data(response).build());
    }

    @PostMapping("/{id:[0-9]+}/payments")
    @RequirePermission("PAYMENTS_RECORD")
    public ResponseEntity<ApiResponse<InvoiceResponse>> recordPayment(
            @PathVariable Long id,
            @RequestBody com.webliix.finance.dto.RecordPaymentRequest req) {
        InvoiceResponse response = invoiceService.recordPayment(id, req);
        return ResponseEntity.ok(ApiResponse.<InvoiceResponse>builder()
                .success(true)
                .message("Payment recorded and applied to invoice successfully")
                .data(response)
                .build());
    }

    @GetMapping("/{id:[0-9]+}/payments")
    @RequirePermission("PAYMENTS_VIEW")
    public ResponseEntity<ApiResponse<List<Payment>>> getPayments(@PathVariable Long id) {
        List<Payment> payments = paymentRepository.findByInvoiceId(id);
        return ResponseEntity.ok(ApiResponse.<List<Payment>>builder()
                .success(true)
                .message("Payments fetched")
                .data(payments)
                .build());
    }

    @GetMapping("/template")
    @RequirePermission(anyOf = {"INVOICES_VIEW", "SETTINGS_MANAGE", "CLIENT_PORTAL_ACCESS"})
    public ResponseEntity<ApiResponse<InvoiceTemplateConfigDto>> getInvoiceTemplate() {
        return ResponseEntity.ok(ApiResponse.<InvoiceTemplateConfigDto>builder()
                .success(true)
                .message("Invoice template configuration fetched")
                .data(invoiceTemplateService.getTemplateConfig())
                .build());
    }

    @PutMapping("/template")
    @RequirePermission(anyOf = {"SETTINGS_MANAGE", "INVOICES_EDIT"})
    public ResponseEntity<ApiResponse<InvoiceTemplateConfigDto>> updateInvoiceTemplate(
            @RequestBody InvoiceTemplateConfigDto request) {
        return ResponseEntity.ok(ApiResponse.<InvoiceTemplateConfigDto>builder()
                .success(true)
                .message("Invoice template saved successfully")
                .data(invoiceTemplateService.updateTemplateConfig(request))
                .build());
    }

    @PostMapping("/template/reset")
    @RequirePermission(anyOf = {"SETTINGS_MANAGE", "INVOICES_EDIT"})
    public ResponseEntity<ApiResponse<InvoiceTemplateConfigDto>> resetInvoiceTemplate() {
        return ResponseEntity.ok(ApiResponse.<InvoiceTemplateConfigDto>builder()
                .success(true)
                .message("Invoice template reset to default")
                .data(invoiceTemplateService.resetTemplateConfig())
                .build());
    }

    @GetMapping("/exchange-rates")
    @RequirePermission(anyOf = {"INVOICES_VIEW", "SETTINGS_MANAGE", "REPORTS_FINANCE_VIEW"})
    public ResponseEntity<ApiResponse<Map<String, Object>>> getExchangeRates() {
        return ResponseEntity.ok(ApiResponse.<Map<String, Object>>builder()
                .success(true)
                .message("FX exchange rates snapshot fetched")
                .data(currencyConversionService.getExchangeRatesSnapshot())
                .build());
    }

    @PutMapping("/exchange-rates")
    @RequirePermission(anyOf = {"SETTINGS_MANAGE", "INVOICES_EDIT"})
    @SuppressWarnings("unchecked")
    public ResponseEntity<ApiResponse<Map<String, Object>>> updateExchangeRates(
            @RequestBody Map<String, Object> body) {
        Map<String, BigDecimal> parsedRates = new java.util.LinkedHashMap<>();
        Boolean autoFetch = body.get("autoFetchEnabled") != null ? Boolean.valueOf(String.valueOf(body.get("autoFetchEnabled"))) : null;
        Object ratesObj = body.get("ratesToInr");
        if (ratesObj instanceof Map<?, ?> rawMap) {
            for (Map.Entry<?, ?> e : rawMap.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    try {
                        parsedRates.put(String.valueOf(e.getKey()), new BigDecimal(String.valueOf(e.getValue())));
                    } catch (NumberFormatException ignored) {}
                }
            }
        }
        return ResponseEntity.ok(ApiResponse.<Map<String, Object>>builder()
                .success(true)
                .message("FX exchange rates updated")
                .data(currencyConversionService.updateExchangeRates(parsedRates, autoFetch))
                .build());
    }

    @PostMapping("/exchange-rates/refresh")
    @RequirePermission(anyOf = {"SETTINGS_MANAGE", "INVOICES_EDIT"})
    public ResponseEntity<ApiResponse<Map<String, Object>>> refreshExchangeRates() {
        return ResponseEntity.ok(ApiResponse.<Map<String, Object>>builder()
                .success(true)
                .message("Live market FX rates refreshed from ECB")
                .data(currencyConversionService.refreshLiveMarketRates())
                .build());
    }
}
