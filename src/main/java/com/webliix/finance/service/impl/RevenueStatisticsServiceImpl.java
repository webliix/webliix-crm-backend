package com.webliix.finance.service.impl;

import com.webliix.crm.customer.service.CustomerMapper;
import com.webliix.finance.dto.MonthlyRevenueResponse;
import com.webliix.finance.dto.ProfitResponse;
import com.webliix.finance.dto.RevenueStatisticsResponse;
import com.webliix.finance.entity.Invoice;
import com.webliix.finance.enums.InvoiceStatus;
import com.webliix.finance.repository.ExpenseRepository;
import com.webliix.finance.repository.InvoiceRepository;
import com.webliix.finance.service.CurrencyConversionService;
import com.webliix.finance.service.RevenueStatisticsService;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Month;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class RevenueStatisticsServiceImpl implements RevenueStatisticsService {

    private final InvoiceRepository invoiceRepository;
    private final ExpenseRepository expenseRepository;
    private final CurrencyConversionService currencyConversionService;

    private String resolveInvoiceCurrency(Invoice inv) {
        if (inv.getCurrency() != null && !inv.getCurrency().isBlank()) {
            return inv.getCurrency().trim().toUpperCase();
        }
        if (inv.getProject() != null && inv.getProject().getCurrency() != null && !inv.getProject().getCurrency().isBlank()) {
            return inv.getProject().getCurrency().trim().toUpperCase();
        }
        if (inv.getCustomer() != null) {
            return CustomerMapper.resolveCurrency(inv.getCustomer().getPreferredCurrency(), inv.getCustomer().getCountry());
        }
        return "INR";
    }

    private BigDecimal toInrTotal(Invoice inv) {
        if (inv.getInrTotalAmount() != null) return inv.getInrTotalAmount();
        return currencyConversionService.convertToInr(inv.getTotalAmount(), resolveInvoiceCurrency(inv), inv.getExchangeRateToInr());
    }

    private BigDecimal toInrPaid(Invoice inv) {
        BigDecimal total = inv.getTotalAmount() != null ? inv.getTotalAmount() : BigDecimal.ZERO;
        BigDecimal paid = inv.getStatus() == InvoiceStatus.PAID
                ? ((inv.getPaidAmount() != null && inv.getPaidAmount().compareTo(BigDecimal.ZERO) > 0) ? inv.getPaidAmount() : total)
                : (inv.getPaidAmount() != null ? inv.getPaidAmount() : BigDecimal.ZERO);
        if (inv.getInrPaidAmount() != null && inv.getStatus() != InvoiceStatus.PAID) {
            return inv.getInrPaidAmount();
        }
        if (inv.getStatus() == InvoiceStatus.PAID && inv.getInrTotalAmount() != null) {
            return inv.getInrTotalAmount();
        }
        return currencyConversionService.convertToInr(paid, resolveInvoiceCurrency(inv), inv.getExchangeRateToInr());
    }

    private BigDecimal toInrPending(Invoice inv) {
        if (inv.getStatus() == InvoiceStatus.PAID) return BigDecimal.ZERO;
        if (inv.getInrPendingAmount() != null) return inv.getInrPendingAmount();
        BigDecimal total = inv.getTotalAmount() != null ? inv.getTotalAmount() : BigDecimal.ZERO;
        BigDecimal paid = inv.getPaidAmount() != null ? inv.getPaidAmount() : BigDecimal.ZERO;
        BigDecimal pending = inv.getPendingAmount() != null ? inv.getPendingAmount() : total.subtract(paid).max(BigDecimal.ZERO);
        return currencyConversionService.convertToInr(pending, resolveInvoiceCurrency(inv), inv.getExchangeRateToInr());
    }

    @Override
    @Cacheable(value = "revenueStatistics", key = "'summary'")
    public RevenueStatisticsResponse getRevenueStatistics() {
        List<Invoice> all = invoiceRepository.findAll();
        long totalInvoices = all.size();
        long paidInvoices = 0;
        long overdueInvoices = 0;

        BigDecimal totalRevenue = BigDecimal.ZERO;
        BigDecimal totalPaid = BigDecimal.ZERO;
        BigDecimal totalPending = BigDecimal.ZERO;

        for (Invoice inv : all) {
            if (inv.getStatus() == InvoiceStatus.PAID) paidInvoices++;
            if (inv.getStatus() == InvoiceStatus.OVERDUE) overdueInvoices++;
            totalRevenue = totalRevenue.add(toInrTotal(inv));
            totalPaid = totalPaid.add(toInrPaid(inv));
            totalPending = totalPending.add(toInrPending(inv));
        }

        RevenueStatisticsResponse response = new RevenueStatisticsResponse();
        response.setTotalRevenue(totalRevenue);
        response.setTotalPaid(totalPaid);
        response.setTotalPending(totalPending);
        response.setTotalInvoices(totalInvoices);
        response.setPaidInvoices(paidInvoices);
        response.setOverdueInvoices(overdueInvoices);
        return response;
    }

    @Override
    @Cacheable(value = "revenueStatistics", key = "'monthly'")
    public List<MonthlyRevenueResponse> getMonthlyRevenue() {
        Map<Month, BigDecimal> monthlyTotals = new EnumMap<>(Month.class);
        int currentYear = java.time.LocalDate.now().getYear();

        for (Invoice inv : invoiceRepository.findAll()) {
            if (inv.getIssueDate() != null) {
                Month m = inv.getIssueDate().getMonth();
                monthlyTotals.merge(m, toInrTotal(inv), BigDecimal::add);
            }
        }

        List<MonthlyRevenueResponse> responses = new ArrayList<>();
        for (Month month : Month.values()) {
            BigDecimal revenue = monthlyTotals.getOrDefault(month, BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            MonthlyRevenueResponse response = new MonthlyRevenueResponse();
            response.setMonth(month.name().substring(0, 3));
            response.setYear(currentYear);
            response.setRevenue(revenue);
            responses.add(response);
        }
        return responses;
    }

    @Override
    @Cacheable(value = "revenueStatistics", key = "'profit'")
    public ProfitResponse getProfitStatistics() {
        RevenueStatisticsResponse revenueStatistics = getRevenueStatistics();
        BigDecimal totalRevenue = revenueStatistics.getTotalRevenue() != null ? revenueStatistics.getTotalRevenue() : BigDecimal.ZERO;
        BigDecimal totalExpense = expenseRepository.sumTotalAmount();
        if (totalExpense == null) {
            totalExpense = BigDecimal.ZERO;
        }

        BigDecimal netProfit = totalRevenue.subtract(totalExpense);
        BigDecimal margin = BigDecimal.ZERO;
        if (totalRevenue.compareTo(BigDecimal.ZERO) > 0) {
            margin = netProfit.multiply(BigDecimal.valueOf(100)).divide(totalRevenue, 2, RoundingMode.HALF_UP);
        }

        ProfitResponse response = new ProfitResponse();
        response.setTotalRevenue(totalRevenue);
        response.setTotalExpense(totalExpense);
        response.setNetProfit(netProfit);
        response.setProfitMargin(margin);
        return response;
    }
}
