package com.webliix.finance.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.webliix.settings.entity.SystemSetting;
import com.webliix.settings.repository.SystemSettingRepository;
import com.webliix.settings.service.SettingsCacheService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
@Slf4j
public class CurrencyConversionService {

    private static final List<String> SUPPORTED_CURRENCIES = List.of("INR", "USD", "EUR", "GBP", "AED", "AUD", "CAD", "SGD");

    private static final Map<String, BigDecimal> BASELINE_FALLBACK_RATES = Map.of(
            "INR", BigDecimal.ONE,
            "USD", new BigDecimal("85.00"),
            "EUR", new BigDecimal("92.00"),
            "GBP", new BigDecimal("108.00"),
            "AED", new BigDecimal("23.15"),
            "AUD", new BigDecimal("55.00"),
            "CAD", new BigDecimal("61.50"),
            "SGD", new BigDecimal("63.50")
    );

    private final SettingsCacheService settingsCacheService;
    private final SystemSettingRepository systemSettingRepository;
    private final ObjectMapper objectMapper;

    private final Map<String, CachedRate> liveRateCache = new ConcurrentHashMap<>();

    private record CachedRate(BigDecimal rate, LocalDate date, String source, LocalDateTime fetchedAt) {}

    public record RateResolution(BigDecimal rateToInr, LocalDate rateDate, String source) {}

    public static String normalizeCurrencyCode(String currency) {
        if (currency == null || currency.isBlank()) return "INR";
        String upper = currency.trim().toUpperCase(Locale.ROOT);
        return SUPPORTED_CURRENCIES.contains(upper) ? upper : upper;
    }

    public static String currencySymbol(String currency) {
        if (currency == null) return "₹";
        return switch (currency.trim().toUpperCase(Locale.ROOT)) {
            case "USD" -> "$";
            case "EUR" -> "€";
            case "GBP" -> "£";
            case "AED" -> "AED ";
            case "AUD" -> "A$";
            case "CAD" -> "C$";
            case "SGD" -> "S$";
            default -> "₹";
        };
    }

    public RateResolution resolveRateToInr(String currencyCode) {
        String code = normalizeCurrencyCode(currencyCode);
        if ("INR".equals(code)) {
            return new RateResolution(BigDecimal.ONE.setScale(6, RoundingMode.HALF_UP), LocalDate.now(), "Base Currency (INR)");
        }

        // 1. Check live cached rate if auto-fetch enabled (6h TTL)
        boolean autoFetch = !"false".equalsIgnoreCase(readSettingValue("currency.auto_fetch_enabled"));
        if (autoFetch) {
            CachedRate cached = liveRateCache.get(code);
            if (cached != null && cached.fetchedAt().isAfter(LocalDateTime.now().minusHours(6))) {
                return new RateResolution(cached.rate(), cached.date(), cached.source());
            }
            CachedRate live = fetchLiveRate(code);
            if (live != null) {
                liveRateCache.put(code, live);
                return new RateResolution(live.rate(), live.date(), live.source());
            }
        }

        // 2. Fall back to CRM-configured setting rate
        String settingVal = readSettingValue("currency.rate." + code + "_TO_INR");
        if (settingVal != null && !settingVal.isBlank()) {
            try {
                BigDecimal parsed = new BigDecimal(settingVal.trim());
                if (parsed.compareTo(BigDecimal.ZERO) > 0) {
                    return new RateResolution(parsed.setScale(6, RoundingMode.HALF_UP), LocalDate.now(), "CRM Settings Rate");
                }
            } catch (NumberFormatException ignored) {}
        }

        // 3. Baseline safe fallback
        BigDecimal base = BASELINE_FALLBACK_RATES.getOrDefault(code, BigDecimal.ONE);
        return new RateResolution(base.setScale(6, RoundingMode.HALF_UP), LocalDate.now(), "Default Reference Rate");
    }

    public BigDecimal convertToInr(BigDecimal originalAmount, String currencyCode, BigDecimal historicalRate) {
        if (originalAmount == null) return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        String code = normalizeCurrencyCode(currencyCode);
        if ("INR".equals(code)) {
            return originalAmount.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal rate = (historicalRate != null && historicalRate.compareTo(BigDecimal.ZERO) > 0)
                ? historicalRate
                : resolveRateToInr(code).rateToInr();
        return originalAmount.multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }

    public Map<String, Object> getExchangeRatesSnapshot() {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, BigDecimal> rates = new LinkedHashMap<>();
        Map<String, String> sources = new LinkedHashMap<>();

        for (String code : SUPPORTED_CURRENCIES) {
            RateResolution res = resolveRateToInr(code);
            rates.put(code, res.rateToInr().setScale(2, RoundingMode.HALF_UP));
            sources.put(code, res.source());
        }

        result.put("baseReportingCurrency", "INR");
        result.put("autoFetchEnabled", !"false".equalsIgnoreCase(readSettingValue("currency.auto_fetch_enabled")));
        result.put("ratesToInr", rates);
        result.put("sources", sources);
        result.put("updatedAt", LocalDateTime.now().toString());
        return result;
    }

    @Transactional
    public Map<String, Object> updateExchangeRates(Map<String, BigDecimal> newRates, Boolean autoFetchEnabled) {
        if (autoFetchEnabled != null) {
            upsertSetting("currency.auto_fetch_enabled", String.valueOf(autoFetchEnabled), "BOOLEAN",
                    "Automatically refresh live FX rates from ECB/Frankfurter when available");
        }
        if (newRates != null) {
            for (Map.Entry<String, BigDecimal> entry : newRates.entrySet()) {
                String code = normalizeCurrencyCode(entry.getKey());
                if ("INR".equals(code) || entry.getValue() == null || entry.getValue().compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                BigDecimal val = entry.getValue().setScale(4, RoundingMode.HALF_UP);
                upsertSetting("currency.rate." + code + "_TO_INR", val.toPlainString(), "NUMBER",
                        code + " to INR Exchange Rate");
                liveRateCache.put(code, new CachedRate(val.setScale(6, RoundingMode.HALF_UP), LocalDate.now(), "CRM Manual Override", LocalDateTime.now()));
            }
        }
        settingsCacheService.reloadCache();
        return getExchangeRatesSnapshot();
    }

    @Transactional
    public Map<String, Object> refreshLiveMarketRates() {
        liveRateCache.clear();
        for (String code : SUPPORTED_CURRENCIES) {
            if ("INR".equals(code)) continue;
            CachedRate live = fetchLiveRate(code);
            if (live != null) {
                liveRateCache.put(code, live);
                BigDecimal persisted = live.rate().setScale(4, RoundingMode.HALF_UP);
                upsertSetting("currency.rate." + code + "_TO_INR", persisted.toPlainString(), "NUMBER",
                        code + " to INR Exchange Rate (" + live.source() + ")");
            }
        }
        settingsCacheService.reloadCache();
        return getExchangeRatesSnapshot();
    }

    private CachedRate fetchLiveRate(String currencyCode) {
        // AED is pegged to USD at 3.6725; Frankfurter supports USD/EUR/GBP/AUD/CAD/SGD -> INR directly.
        try {
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(2))
                    .build();

            String fetchBase = "AED".equals(currencyCode) ? "USD" : currencyCode;
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.frankfurter.app/latest?from=" + fetchBase + "&to=INR"))
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200 && response.body() != null) {
                JsonNode root = objectMapper.readTree(response.body());
                JsonNode ratesNode = root.path("rates").path("INR");
                if (!ratesNode.isMissingNode() && ratesNode.isNumber()) {
                    BigDecimal rate = ratesNode.decimalValue();
                    if ("AED".equals(currencyCode)) {
                        rate = rate.divide(new BigDecimal("3.6725"), 6, RoundingMode.HALF_UP);
                    }
                    LocalDate date = root.hasNonNull("date") ? LocalDate.parse(root.get("date").asText()) : LocalDate.now();
                    return new CachedRate(rate.setScale(6, RoundingMode.HALF_UP), date, "Frankfurter ECB Live", LocalDateTime.now());
                }
            }
        } catch (Exception ex) {
            log.debug("Live FX lookup skipped/unavailable for {}: {}", currencyCode, ex.getMessage());
        }
        return null;
    }

    private String readSettingValue(String key) {
        try {
            SystemSetting s = settingsCacheService.getByKey(key);
            return s != null ? s.getSettingValue() : null;
        } catch (Exception ex) {
            return null;
        }
    }

    private void upsertSetting(String key, String value, String dataType, String description) {
        SystemSetting setting = systemSettingRepository.findBySettingKey(key).orElse(null);
        if (setting == null) {
            setting = SystemSetting.builder()
                    .settingKey(key)
                    .settingValue(value)
                    .settingGroup("FINANCE")
                    .dataType(dataType)
                    .description(description)
                    .editable(true)
                    .createdAt(LocalDateTime.now())
                    .updatedAt(LocalDateTime.now())
                    .build();
        } else {
            setting.setSettingValue(value);
            setting.setUpdatedAt(LocalDateTime.now());
        }
        systemSettingRepository.save(setting);
    }
}
