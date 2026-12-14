package ro.uaic.feaa.sdbis.supplychain.shared.fx;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Enterprise Foreign Exchange (FX) Conversion Service.
 * <p>
 * Maintains canonical rates anchored to RON (1 unit of currency = X RON) using
 * live ECB / Frankfurter reference rates cached for 6 hours, with deterministic
 * configured fallback rates when running offline or inside isolated networks.
 * All monetary conversions use {@link BigDecimal} with {@link RoundingMode#HALF_UP}.
 * </p>
 */
@Service
public class ExchangeRateService {

    private static final Logger log = LoggerFactory.getLogger(ExchangeRateService.class);
    private static final Duration CACHE_TTL = Duration.ofHours(6);

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final BigDecimal fallbackEurToRon;
    private final BigDecimal fallbackUsdToRon;
    private final BigDecimal fallbackGbpToRon;

    private volatile CachedRates cachedRates;

    public record FxSnapshot(
            String baseCurrency,
            LocalDate asOfDate,
            String source,
            Map<String, BigDecimal> ratesToBase
    ) {}

    private record CachedRates(
            Map<String, BigDecimal> unitsPerRonInverse, // 1 CUR = X RON
            LocalDate asOfDate,
            String source,
            Instant fetchedAt
    ) {}

    public ExchangeRateService(
            ObjectMapper objectMapper,
            @Value("${supplychain.fx.fallback.eur-ron:4.9765}") BigDecimal fallbackEurToRon,
            @Value("${supplychain.fx.fallback.usd-ron:4.5850}") BigDecimal fallbackUsdToRon,
            @Value("${supplychain.fx.fallback.gbp-ron:5.8250}") BigDecimal fallbackGbpToRon) {
        this.objectMapper = objectMapper;
        this.fallbackEurToRon = fallbackEurToRon;
        this.fallbackUsdToRon = fallbackUsdToRon;
        this.fallbackGbpToRon = fallbackGbpToRon;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();
    }

    /**
     * Converts {@code amount} from {@code fromCurrency} to {@code toCurrency}
     * with banking precision (intermediate scale 6, final scale 2 HALF_UP).
     */
    public BigDecimal convert(BigDecimal amount, String fromCurrency, String toCurrency) {
        if (amount == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        String from = normalize(fromCurrency);
        String to = normalize(toCurrency);
        if (from.equals(to) || amount.compareTo(BigDecimal.ZERO) == 0) {
            return amount.setScale(2, RoundingMode.HALF_UP);
        }

        Map<String, BigDecimal> toRon = getRates().unitsPerRonInverse();
        BigDecimal fromRateToRon = toRon.getOrDefault(from, BigDecimal.ONE);
        BigDecimal toRateToRon = toRon.getOrDefault(to, BigDecimal.ONE);

        // amount_in_ron = amount * fromRateToRon; result = amount_in_ron / toRateToRon
        BigDecimal inRon = amount.multiply(fromRateToRon);
        return inRon.divide(toRateToRon, 2, RoundingMode.HALF_UP);
    }

    /**
     * Returns an FX snapshot where each entry represents how many units of {@code baseCurrency}
     * equal 1 unit of the keyed currency (e.g. for base=RON: EUR -> 4.9765, USD -> 4.5850, RON -> 1.0000).
     */
    public FxSnapshot getSnapshot(String baseCurrency) {
        String base = normalize(baseCurrency);
        CachedRates current = getRates();
        Map<String, BigDecimal> toRon = current.unitsPerRonInverse();
        BigDecimal baseToRon = toRon.getOrDefault(base, BigDecimal.ONE);

        Map<String, BigDecimal> ratesToBase = new LinkedHashMap<>();
        for (Map.Entry<String, BigDecimal> entry : toRon.entrySet()) {
            String code = entry.getKey();
            BigDecimal rate = code.equals(base)
                    ? BigDecimal.ONE.setScale(4, RoundingMode.HALF_UP)
                    : entry.getValue().divide(baseToRon, 4, RoundingMode.HALF_UP);
            ratesToBase.put(code, rate);
        }

        return new FxSnapshot(
                base,
                current.asOfDate(),
                current.source(),
                Collections.unmodifiableMap(ratesToBase)
        );
    }

    public String normalize(String currency) {
        if (currency == null || currency.isBlank()) return "RON";
        String upper = currency.trim().toUpperCase(Locale.ROOT);
        return switch (upper) {
            case "RON", "EUR", "USD", "GBP" -> upper;
            default -> "RON";
        };
    }

    private CachedRates getRates() {
        CachedRates existing = this.cachedRates;
        if (existing != null && Duration.between(existing.fetchedAt(), Instant.now()).compareTo(CACHE_TTL) < 0) {
            return existing;
        }
        synchronized (this) {
            existing = this.cachedRates;
            if (existing != null && Duration.between(existing.fetchedAt(), Instant.now()).compareTo(CACHE_TTL) < 0) {
                return existing;
            }
            CachedRates refreshed = fetchLiveOrFallback();
            this.cachedRates = refreshed;
            return refreshed;
        }
    }

    private CachedRates fetchLiveOrFallback() {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.frankfurter.app/latest?from=EUR&to=RON,USD,GBP"))
                    .timeout(Duration.ofSeconds(4))
                    .header("Accept", "application/json")
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200 && response.body() != null) {
                JsonNode root = objectMapper.readTree(response.body());
                JsonNode ratesNode = root.path("rates");
                if (ratesNode.has("RON") && ratesNode.has("USD")) {
                    BigDecimal eurToRon = ratesNode.path("RON").decimalValue();
                    BigDecimal eurToUsd = ratesNode.path("USD").decimalValue();
                    BigDecimal eurToGbp = ratesNode.has("GBP")
                            ? ratesNode.path("GBP").decimalValue()
                            : BigDecimal.ZERO;

                    if (eurToRon.compareTo(BigDecimal.ZERO) > 0 && eurToUsd.compareTo(BigDecimal.ZERO) > 0) {
                        Map<String, BigDecimal> map = new LinkedHashMap<>();
                        map.put("RON", BigDecimal.ONE.setScale(4, RoundingMode.HALF_UP));
                        map.put("EUR", eurToRon.setScale(4, RoundingMode.HALF_UP));
                        map.put("USD", eurToRon.divide(eurToUsd, 4, RoundingMode.HALF_UP));
                        if (eurToGbp.compareTo(BigDecimal.ZERO) > 0) {
                            map.put("GBP", eurToRon.divide(eurToGbp, 4, RoundingMode.HALF_UP));
                        } else {
                            map.put("GBP", fallbackGbpToRon);
                        }

                        LocalDate asOf = root.has("date")
                                ? LocalDate.parse(root.path("date").asText())
                                : LocalDate.now();
                        log.info("[FX] Loaded live ECB reference rates (as of {}): 1 EUR = {} RON, 1 USD = {} RON",
                                asOf, map.get("EUR"), map.get("USD"));
                        return new CachedRates(Collections.unmodifiableMap(map), asOf, "ECB Reference (Live)", Instant.now());
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("[FX] Live ECB rate fetch unavailable ({}); using configured reference rates.", ex.getMessage());
        }

        Map<String, BigDecimal> fallback = new LinkedHashMap<>();
        fallback.put("RON", BigDecimal.ONE.setScale(4, RoundingMode.HALF_UP));
        fallback.put("EUR", fallbackEurToRon.setScale(4, RoundingMode.HALF_UP));
        fallback.put("USD", fallbackUsdToRon.setScale(4, RoundingMode.HALF_UP));
        fallback.put("GBP", fallbackGbpToRon.setScale(4, RoundingMode.HALF_UP));
        return new CachedRates(
                Collections.unmodifiableMap(fallback),
                LocalDate.now(),
                "BNR Reference (Configured)",
                Instant.now()
        );
    }
}
