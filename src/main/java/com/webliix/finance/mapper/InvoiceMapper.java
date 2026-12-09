package com.webliix.finance.mapper;

import com.webliix.finance.dto.CreateInvoiceRequest;
import com.webliix.finance.dto.InvoiceItemResponse;
import com.webliix.finance.dto.InvoiceResponse;
import com.webliix.finance.entity.Invoice;
import com.webliix.finance.entity.InvoiceItem;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

public class InvoiceMapper {

    public static Invoice toEntity(CreateInvoiceRequest req) {
        Invoice invoice = Invoice.builder()
                .currency(req.getCurrency() != null && !req.getCurrency().isBlank() ? req.getCurrency().trim().toUpperCase() : null)
                .issueDate(req.getIssueDate())
                .dueDate(req.getDueDate())
                .taxAmount(req.getTaxAmount())
                .discountAmount(req.getDiscountAmount())
                .notes(req.getNotes())
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();

        BigDecimal subtotal = BigDecimal.ZERO;
        if (req.getItems() != null) {
            List<InvoiceItem> items = req.getItems().stream().map(i -> {
                InvoiceItem item = InvoiceItem.builder()
                        .itemName(i.getItemName())
                        .description(i.getDescription())
                        .quantity(i.getQuantity())
                        .unitPrice(i.getUnitPrice())
                        .totalPrice(i.getUnitPrice() == null ? BigDecimal.ZERO : i.getUnitPrice().multiply(i.getQuantity() == null ? BigDecimal.ZERO : BigDecimal.valueOf(i.getQuantity())))
                        .invoice(invoice)
                        .build();
                return item;
            }).collect(Collectors.toList());
            invoice.setItems(items);
            subtotal = items.stream().map(InvoiceItem::getTotalPrice).filter(p -> p != null).reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        BigDecimal tax = req.getTaxAmount() == null ? BigDecimal.ZERO : req.getTaxAmount();
        BigDecimal discount = req.getDiscountAmount() == null ? BigDecimal.ZERO : req.getDiscountAmount();
        invoice.setSubtotal(subtotal);
        invoice.setTaxAmount(tax);
        invoice.setDiscountAmount(discount);
        invoice.setTotalAmount(subtotal.add(tax).subtract(discount));
        invoice.setPaidAmount(BigDecimal.ZERO);
        invoice.setPendingAmount(invoice.getTotalAmount());
        invoice.setStatus(com.webliix.finance.enums.InvoiceStatus.DRAFT);

        return invoice;
    }

    public static InvoiceResponse toResponse(Invoice invoice) {
        BigDecimal total = invoice.getTotalAmount() != null ? invoice.getTotalAmount() : BigDecimal.ZERO;
        BigDecimal paid = invoice.getPaidAmount() != null ? invoice.getPaidAmount() : BigDecimal.ZERO;
        InvoiceResponse res = new InvoiceResponse();
        res.setId(invoice.getId());
        res.setInvoiceNumber(invoice.getInvoiceNumber());
        if (invoice.getCustomer() != null) {
            res.setCustomerId(invoice.getCustomer().getId());
            res.setCustomerName(invoice.getCustomer().getContactPerson());
            res.setCustomerCompanyName(invoice.getCustomer().getCompanyName());
            res.setCustomerEmail(invoice.getCustomer().getEmail());
            res.setCustomerPhone(invoice.getCustomer().getPhone());
            StringBuilder addr = new StringBuilder();
            if (invoice.getCustomer().getAddress() != null && !invoice.getCustomer().getAddress().isBlank()) addr.append(invoice.getCustomer().getAddress());
            if (invoice.getCustomer().getCity() != null && !invoice.getCustomer().getCity().isBlank()) addr.append(addr.length() > 0 ? ", " : "").append(invoice.getCustomer().getCity());
            if (invoice.getCustomer().getState() != null && !invoice.getCustomer().getState().isBlank()) addr.append(addr.length() > 0 ? ", " : "").append(invoice.getCustomer().getState());
            if (invoice.getCustomer().getCountry() != null && !invoice.getCustomer().getCountry().isBlank()) addr.append(addr.length() > 0 ? ", " : "").append(invoice.getCustomer().getCountry());
            res.setCustomerAddress(addr.toString());
            res.setCustomerGstNumber(invoice.getCustomer().getGstNumber());
            res.setCustomerCountry(invoice.getCustomer().getCountry());
        }
        String resolvedCurrency = invoice.getCurrency();
        if (invoice.getProject() != null) {
            res.setProjectId(invoice.getProject().getId());
            res.setProjectName(invoice.getProject().getProjectName());
            res.setProjectCode(invoice.getProject().getProjectCode());
            res.setProjectDescription(invoice.getProject().getDescription());
            res.setProjectStatus(invoice.getProject().getStatus() != null ? invoice.getProject().getStatus().name() : null);
            res.setProjectBillingType(invoice.getProject().getBillingType());
            res.setProjectBudget(invoice.getProject().getBudget());
            res.setProjectStartDate(invoice.getProject().getStartDate());
            res.setProjectExpectedEndDate(invoice.getProject().getExpectedEndDate());
            if (resolvedCurrency == null || resolvedCurrency.isBlank()) {
                resolvedCurrency = invoice.getProject().getCurrency();
            }
        }
        if ((resolvedCurrency == null || resolvedCurrency.isBlank()) && invoice.getCustomer() != null) {
            resolvedCurrency = com.webliix.crm.customer.service.CustomerMapper.resolveCurrency(
                    invoice.getCustomer().getPreferredCurrency(),
                    invoice.getCustomer().getCountry()
            );
        }
        String finalCurrency = (resolvedCurrency != null && !resolvedCurrency.isBlank()) ? resolvedCurrency.trim().toUpperCase() : "INR";
        res.setCurrency(finalCurrency);
        BigDecimal rate = invoice.getExchangeRateToInr();
        if (rate == null) {
            rate = "INR".equals(finalCurrency) ? BigDecimal.ONE : null;
        }
        res.setExchangeRateToInr(rate);
        res.setInrTotalAmount(invoice.getInrTotalAmount());
        res.setInrPaidAmount(invoice.getInrPaidAmount());
        res.setInrPendingAmount(invoice.getInrPendingAmount());
        res.setExchangeRateDate(invoice.getExchangeRateDate());
        res.setExchangeRateSource(invoice.getExchangeRateSource());
        res.setIssueDate(invoice.getIssueDate());
        res.setDueDate(invoice.getDueDate());
        res.setSubtotal(invoice.getSubtotal());
        res.setTaxAmount(invoice.getTaxAmount());
        res.setDiscountAmount(invoice.getDiscountAmount());
        res.setTotalAmount(total);
        if (invoice.getStatus() == com.webliix.finance.enums.InvoiceStatus.PAID) {
            if (paid.compareTo(BigDecimal.ZERO) == 0 && total.compareTo(BigDecimal.ZERO) > 0) {
                paid = total;
            }
            res.setPaidAmount(paid);
            res.setPendingAmount(BigDecimal.ZERO);
        } else {
            BigDecimal pending = invoice.getPendingAmount();
            if (pending == null) {
                pending = total.subtract(paid);
            }
            if (pending.compareTo(BigDecimal.ZERO) < 0) {
                pending = BigDecimal.ZERO;
            }
            res.setPaidAmount(paid);
            res.setPendingAmount(pending);
        }
        res.setStatus(invoice.getStatus());
        res.setTransactionReference(invoice.getTransactionReference() != null ? invoice.getTransactionReference() : 
                (invoice.getStatus() == com.webliix.finance.enums.InvoiceStatus.PAID ? "TXN-" + invoice.getInvoiceNumber() : null));
        res.setPaymentMethod(invoice.getPaymentMethod() != null ? invoice.getPaymentMethod() : 
                (invoice.getStatus() == com.webliix.finance.enums.InvoiceStatus.PAID ? "BANK_TRANSFER" : null));
        res.setPaidDate(invoice.getPaidDate() != null ? invoice.getPaidDate() : 
                (invoice.getStatus() == com.webliix.finance.enums.InvoiceStatus.PAID ? (invoice.getUpdatedAt() != null ? invoice.getUpdatedAt().toLocalDate() : invoice.getIssueDate()) : null));
        res.setNotes(invoice.getNotes());
        try {
            if (invoice.getItems() != null && org.hibernate.Hibernate.isInitialized(invoice.getItems())) {
                res.setItems(invoice.getItems().stream().map(item -> {
                    InvoiceItemResponse ir = new InvoiceItemResponse();
                    ir.setId(item.getId());
                    ir.setItemName(item.getItemName());
                    ir.setDescription(item.getDescription());
                    ir.setQuantity(item.getQuantity());
                    ir.setUnitPrice(item.getUnitPrice());
                    ir.setTotalPrice(item.getTotalPrice());
                    return ir;
                }).collect(Collectors.toList()));
            } else {
                res.setItems(java.util.Collections.emptyList());
            }
        } catch (Exception ex) {
            res.setItems(java.util.Collections.emptyList());
        }
        res.setCreatedAt(invoice.getCreatedAt());
        res.setUpdatedAt(invoice.getUpdatedAt());
        return res;
    }
}
