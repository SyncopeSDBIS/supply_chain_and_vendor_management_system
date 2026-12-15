package ro.uaic.feaa.sdbis.supplychain.shared.fx;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import ro.uaic.feaa.sdbis.supplychain.shared.resilience.ResilienceConfig;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Enterprise Foreign Exchange (FX) Conversion Service.
 * <p>
 * Resolution hierarchy (zero silent lying):
 * <ol>
 *   <li><b>Primary Online Feed:</b> Official National Bank of Romania (BNR) XML ({@code https://www.bnr.ro/nbrfxrates.xml})</li>
 *   <li><b>Secondary Online Failover:</b> ECB / Frankfurter REST API ({@code https://api.frankfurter.app/latest})</li>
 *   <li><b>Persisted Database Last-Known-Good:</b> {@code fx_rates} table in PostgreSQL/H2 (marked {@code live=false, stale=true})</li>
 *   <li><b>Configured Emergency Fallback:</b> Only when offline AND database has zero rows; retried automatically every 5 minutes.</li>
 * </ol>
 * All monetary conversions use {@link BigDecimal} with 6-digit intermediate precision and {@link RoundingMode#HALF_UP}.
 * </p>
 */
@Service
public class ExchangeRateService {

    private static final Logger log = LoggerFactory.getLogger(ExchangeRateService.class);
    private static final Duration LIVE_CACHE_TTL = Duration.ofHours(4);
    private static final Duration FALLBACK_RETRY_TTL = Duration.ofMinutes(5);

    private static final String BNR_XML_URL = "https://curs.bnr.ro/nbrfxrates.xml";
    private static final String FRANKFURTER_URL = "https://api.frankfurter.dev/v1/latest?base=EUR&symbols=RON,USD,GBP,CHF,PLN,HUF";
    private static final List<String> PRIORITY_CURRENCIES = List.of("RON", "EUR", "USD", "GBP", "CHF");

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final ObjectProvider<FxRateRepository> fxRateRepositoryProvider;
    private final CircuitBreakerRegistry circuitBreakerRegistry;
    private final RetryRegistry retryRegistry;
    private final boolean onlineEnabled;
    private final BigDecimal fallbackEurToRon;
    private final BigDecimal fallbackUsdToRon;
    private final BigDecimal fallbackGbpToRon;
    private final BigDecimal fallbackChfToRon;

    private volatile CachedRates cachedRates;

    public record FxSnapshot(
            String baseCurrency,
            LocalDate asOfDate,
            String source,
            Map<String, BigDecimal> ratesToBase,
            boolean live,
            boolean stale,
            Instant fetchedAt,
            List<String> supportedCurrencies
    ) {}

    public record FxConversionResult(
            BigDecimal amount,
            String fromCurrency,
            String toCurrency,
            BigDecimal convertedAmount,
            BigDecimal rate,
            LocalDate asOfDate,
            String source,
            boolean live
    ) {}

    record CachedRates(
            Map<String, BigDecimal> unitsPerRon, // 1 CUR = X RON (scale 6)
            LocalDate asOfDate,
            String source,
            boolean live,
            boolean stale,
            Instant fetchedAt
    ) {}

    /**
     * Backward-compatible constructor for unit tests without Spring/JPA.
     */
    public ExchangeRateService(
            ObjectMapper objectMapper,
            BigDecimal fallbackEurToRon,
            BigDecimal fallbackUsdToRon,
            BigDecimal fallbackGbpToRon) {
        this(objectMapper, null, null, null, true, fallbackEurToRon, fallbackUsdToRon, fallbackGbpToRon, new BigDecimal("5.7485"));
    }

    public ExchangeRateService(
            ObjectMapper objectMapper,
            ObjectProvider<FxRateRepository> fxRateRepositoryProvider,
            boolean onlineEnabled,
            BigDecimal fallbackEurToRon,
            BigDecimal fallbackUsdToRon,
            BigDecimal fallbackGbpToRon,
            BigDecimal fallbackChfToRon) {
        this(objectMapper, fxRateRepositoryProvider, null, null, onlineEnabled,
                fallbackEurToRon, fallbackUsdToRon, fallbackGbpToRon, fallbackChfToRon);
    }

    @Autowired
    public ExchangeRateService(
            ObjectMapper objectMapper,
            @Autowired(required = false) ObjectProvider<FxRateRepository> fxRateRepositoryProvider,
            @Autowired(required = false) CircuitBreakerRegistry circuitBreakerRegistry,
            @Autowired(required = false) RetryRegistry retryRegistry,
            @Value("${supplychain.fx.online-enabled:true}") boolean onlineEnabled,
            @Value("${supplychain.fx.fallback.eur-ron:5.3487}") BigDecimal fallbackEurToRon,
            @Value("${supplychain.fx.fallback.usd-ron:4.9698}") BigDecimal fallbackUsdToRon,
            @Value("${supplychain.fx.fallback.gbp-ron:6.4075}") BigDecimal fallbackGbpToRon,
            @Value("${supplychain.fx.fallback.chf-ron:5.7485}") BigDecimal fallbackChfToRon) {
        this.objectMapper = objectMapper;
        this.fxRateRepositoryProvider = fxRateRepositoryProvider;
        this.circuitBreakerRegistry = circuitBreakerRegistry;
        this.retryRegistry = retryRegistry;
        this.onlineEnabled = onlineEnabled;
        this.fallbackEurToRon = fallbackEurToRon;
        this.fallbackUsdToRon = fallbackUsdToRon;
        this.fallbackGbpToRon = fallbackGbpToRon;
        this.fallbackChfToRon = fallbackChfToRon;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    /**
     * Converts {@code amount} from {@code fromCurrency} to {@code toCurrency} at current spot rates
     * with banking precision (6-digit intermediate, 2-digit final HALF_UP).
     */
    public BigDecimal convert(BigDecimal amount, String fromCurrency, String toCurrency) {
        return convert(amount, fromCurrency, toCurrency, null);
    }

    /**
     * Converts {@code amount} using historical persisted FX rates on or before {@code asOfDate} when available,
     * falling back to current spot rates if no historical record exists for that date.
     */
    public BigDecimal convert(BigDecimal amount, String fromCurrency, String toCurrency, LocalDate asOfDate) {
        if (amount == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        String from = normalize(fromCurrency);
        String to = normalize(toCurrency);
        if (from.equals(to) || amount.compareTo(BigDecimal.ZERO) == 0) {
            return amount.setScale(2, RoundingMode.HALF_UP);
        }

        BigDecimal rate = getRate(from, to, asOfDate);
        return amount.multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Returns the exact conversion rate: 1 unit of {@code fromCurrency} = X units of {@code toCurrency} (scale 6).
     */
    public BigDecimal getRate(String fromCurrency, String toCurrency) {
        return getRate(fromCurrency, toCurrency, null);
    }

    public BigDecimal getRate(String fromCurrency, String toCurrency, LocalDate asOfDate) {
        String from = normalize(fromCurrency);
        String to = normalize(toCurrency);
        if (from.equals(to)) {
            return BigDecimal.ONE.setScale(6, RoundingMode.HALF_UP);
        }

        BigDecimal fromRateToRon = resolveRateToRon(from, asOfDate);
        BigDecimal toRateToRon = resolveRateToRon(to, asOfDate);
        return fromRateToRon.divide(toRateToRon, 6, RoundingMode.HALF_UP);
    }

    public FxConversionResult convertDetailed(BigDecimal amount, String fromCurrency, String toCurrency, LocalDate asOfDate) {
        String from = normalize(fromCurrency);
        String to = normalize(toCurrency);
        BigDecimal safeAmount = amount != null ? amount : BigDecimal.ZERO;
        CachedRates current = getRates();
        BigDecimal rate = getRate(from, to, asOfDate);
        BigDecimal converted = safeAmount.multiply(rate).setScale(2, RoundingMode.HALF_UP);
        LocalDate effectiveDate = asOfDate != null ? asOfDate : current.asOfDate();
        return new FxConversionResult(
                safeAmount.setScale(2, RoundingMode.HALF_UP),
                from,
                to,
                converted,
                rate,
                effectiveDate,
                current.source(),
                current.live()
        );
    }

    /**
     * Returns an FX snapshot where each entry represents how many units of {@code baseCurrency}
     * equal 1 unit of the keyed currency (e.g. for base=RON: EUR -> 4.9765, USD -> 4.5850, RON -> 1.0000).
     */
    public FxSnapshot getSnapshot(String baseCurrency) {
        String base = normalize(baseCurrency);
        CachedRates current = getRates();
        return buildSnapshot(base, current);
    }

    /**
     * Forces an immediate online refresh from BNR XML / ECB Frankfurter, persists to database,
     * updates in-memory cache, and returns the fresh snapshot.
     */
    public FxSnapshot forceRefresh(String baseCurrency) {
        String base = normalize(baseCurrency);
        synchronized (this) {
            CachedRates refreshed = fetchLiveOrFallback();
            this.cachedRates = refreshed;
            return buildSnapshot(base, refreshed);
        }
    }

    /**
     * Strict ISO-4217 currency normalization.
     * Blank/null defaults to RON; invalid currency codes throw {@link IllegalArgumentException}
     * instead of silently corrupting financial amounts to RON.
     */
    public String normalize(String currency) {
        if (currency == null || currency.isBlank()) {
            return "RON";
        }
        String upper = currency.trim().toUpperCase(Locale.ROOT);
        if (upper.length() != 3) {
            throw new IllegalArgumentException("Invalid ISO-4217 currency code: '" + currency + "'");
        }
        try {
            return Currency.getInstance(upper).getCurrencyCode();
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Unsupported ISO-4217 currency code: '" + currency + "'", ex);
        }
    }

    private FxSnapshot buildSnapshot(String base, CachedRates current) {
        Map<String, BigDecimal> toRon = current.unitsPerRon();
        BigDecimal baseToRon = toRon.get(base);
        if (baseToRon == null || baseToRon.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("No FX rate available for base currency: " + base);
        }

        Map<String, BigDecimal> ratesToBase = new LinkedHashMap<>();
        List<String> orderedCodes = orderCurrencies(toRon);
        for (String code : orderedCodes) {
            BigDecimal codeToRon = toRon.get(code);
            BigDecimal rate = code.equals(base)
                    ? BigDecimal.ONE.setScale(4, RoundingMode.HALF_UP)
                    : codeToRon.divide(baseToRon, 4, RoundingMode.HALF_UP);
            ratesToBase.put(code, rate);
        }

        return new FxSnapshot(
                base,
                current.asOfDate(),
                current.source(),
                Collections.unmodifiableMap(ratesToBase),
                current.live(),
                current.stale(),
                current.fetchedAt(),
                Collections.unmodifiableList(orderedCodes)
        );
    }

    private List<String> orderCurrencies(Map<String, BigDecimal> toRon) {
        List<String> ordered = new ArrayList<>();
        for (String prio : PRIORITY_CURRENCIES) {
            if (toRon.containsKey(prio)) {
                ordered.add(prio);
            }
        }
        List<String> rest = new ArrayList<>();
        for (String code : toRon.keySet()) {
            if (!ordered.contains(code)) {
                rest.add(code);
            }
        }
        Collections.sort(rest);
        ordered.addAll(rest);
        return ordered;
    }

    private BigDecimal resolveRateToRon(String currency, LocalDate asOfDate) {
        if ("RON".equals(currency)) {
            return BigDecimal.ONE.setScale(6, RoundingMode.HALF_UP);
        }
        if (asOfDate != null) {
            FxRateRepository repo = getRepository();
            if (repo != null) {
                Optional<FxRateEntity> historical = repo
                        .findFirstByCurrencyCodeAndRateDateLessThanEqualOrderByRateDateDesc(currency, asOfDate);
                if (historical.isPresent() && historical.get().getRateToRon().compareTo(BigDecimal.ZERO) > 0) {
                    return historical.get().getRateToRon();
                }
            }
        }
        Map<String, BigDecimal> spot = getRates().unitsPerRon();
        BigDecimal rate = spot.get(currency);
        if (rate == null || rate.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("No FX rate available for currency: " + currency);
        }
        return rate;
    }

    private CachedRates getRates() {
        CachedRates existing = this.cachedRates;
        if (isCacheValid(existing)) {
            return existing;
        }
        synchronized (this) {
            existing = this.cachedRates;
            if (isCacheValid(existing)) {
                return existing;
            }
            CachedRates refreshed = fetchLiveOrFallback();
            this.cachedRates = refreshed;
            return refreshed;
        }
    }

    private boolean isCacheValid(CachedRates existing) {
        if (existing == null) return false;
        Duration ttl = existing.live() ? LIVE_CACHE_TTL : FALLBACK_RETRY_TTL;
        return Duration.between(existing.fetchedAt(), Instant.now()).compareTo(ttl) < 0;
    }

    private CachedRates fetchLiveOrFallback() {
        if (onlineEnabled) {
            // 1. Primary Online Provider: Official BNR XML feed
            Optional<CachedRates> bnr = fetchFromBnrXml();
            if (bnr.isPresent()) {
                persistRates(bnr.get());
                return bnr.get();
            }

            // 2. Secondary Online Provider: ECB / Frankfurter REST API
            Optional<CachedRates> ecb = fetchFromFrankfurter();
            if (ecb.isPresent()) {
                persistRates(ecb.get());
                return ecb.get();
            }
        }

        // 3. Last-Known-Good from Database (fx_rates table)
        Optional<CachedRates> fromDb = loadLatestFromDatabase();
        if (fromDb.isPresent()) {
            log.warn("[FX] Online providers unavailable; using persisted DB rates from {} ({}). Will retry in {} min.",
                    fromDb.get().asOfDate(), fromDb.get().source(), FALLBACK_RETRY_TTL.toMinutes());
            return fromDb.get();
        }

        // 4. Configured Emergency Fallback (short 5-min retry TTL, explicitly marked non-live & stale)
        Map<String, BigDecimal> fallback = new LinkedHashMap<>();
        fallback.put("RON", BigDecimal.ONE.setScale(6, RoundingMode.HALF_UP));
        fallback.put("EUR", fallbackEurToRon.setScale(6, RoundingMode.HALF_UP));
        fallback.put("USD", fallbackUsdToRon.setScale(6, RoundingMode.HALF_UP));
        fallback.put("GBP", fallbackGbpToRon.setScale(6, RoundingMode.HALF_UP));
        fallback.put("CHF", fallbackChfToRon.setScale(6, RoundingMode.HALF_UP));
        log.warn("[FX] All online FX feeds and DB cache unavailable; using emergency configured fallback (retry in {} min).",
                FALLBACK_RETRY_TTL.toMinutes());
        return new CachedRates(
                Collections.unmodifiableMap(fallback),
                LocalDate.now(),
                "Emergency Configured Fallback (Offline)",
                false,
                true,
                Instant.now()
        );
    }

    private Optional<CachedRates> fetchFromBnrXml() {
        return executeResilientFetch(ResilienceConfig.CB_FX_BNR, () -> {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(BNR_XML_URL))
                    .timeout(Duration.ofSeconds(4))
                    .header("Accept", "application/xml, text/xml")
                    .header("User-Agent", "TridentSupplyChainERP/1.0")
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200 || response.body() == null || response.body().isBlank()) {
                throw new IllegalStateException("BNR XML returned HTTP " + response.statusCode());
            }
            return parseBnrXml(response.body())
                    .orElseThrow(() -> new IllegalStateException("BNR XML payload did not contain valid EUR/USD rates"));
        }, "BNR XML");
    }

    /**
     * Parses official BNR XML (XXE-hardened) into normalized 1 CUR = X RON rates.
     */
    Optional<CachedRates> parseBnrXml(String xmlBody) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);

            DocumentBuilder builder = factory.newDocumentBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(xmlBody)));

            NodeList cubes = doc.getElementsByTagName("Cube");
            if (cubes.getLength() == 0) {
                return Optional.empty();
            }

            Element cube = (Element) cubes.item(0);
            String dateAttr = cube.getAttribute("date");
            LocalDate asOf = (dateAttr != null && !dateAttr.isBlank()) ? LocalDate.parse(dateAttr.trim()) : LocalDate.now();

            Map<String, BigDecimal> map = new LinkedHashMap<>();
            map.put("RON", BigDecimal.ONE.setScale(6, RoundingMode.HALF_UP));

            NodeList rateNodes = cube.getElementsByTagName("Rate");
            for (int i = 0; i < rateNodes.getLength(); i++) {
                Element rateEl = (Element) rateNodes.item(i);
                String code = rateEl.getAttribute("currency");
                String rawValue = rateEl.getTextContent();
                if (code == null || code.isBlank() || rawValue == null || rawValue.isBlank()) {
                    continue;
                }
                String upperCode = code.trim().toUpperCase(Locale.ROOT);
                // Skip non-ISO-4217 entries like XAU/XDR if not standard 3-letter currency or handle cleanly
                if (upperCode.length() != 3 || "XAU".equals(upperCode) || "XDR".equals(upperCode)) {
                    continue;
                }
                int multiplier = 1;
                String multAttr = rateEl.getAttribute("multiplier");
                if (multAttr != null && !multAttr.isBlank()) {
                    multiplier = Integer.parseInt(multAttr.trim());
                }
                BigDecimal rawRate = new BigDecimal(rawValue.trim());
                if (rawRate.compareTo(BigDecimal.ZERO) > 0 && multiplier > 0) {
                    BigDecimal unitRate = rawRate.divide(BigDecimal.valueOf(multiplier), 6, RoundingMode.HALF_UP);
                    map.put(upperCode, unitRate);
                }
            }

            if (map.containsKey("EUR") && map.containsKey("USD")) {
                log.info("[FX] Loaded live official BNR rates (as of {}): 1 EUR = {} RON, 1 USD = {} RON ({} currencies)",
                        asOf, map.get("EUR"), map.get("USD"), map.size());
                return Optional.of(new CachedRates(
                        Collections.unmodifiableMap(map),
                        asOf,
                        "BNR Official (Live)",
                        true,
                        false,
                        Instant.now()
                ));
            }
        } catch (Exception ex) {
            log.warn("[FX] Failed to parse BNR XML payload: {}", ex.getMessage());
        }
        return Optional.empty();
    }

    private Optional<CachedRates> fetchFromFrankfurter() {
        return executeResilientFetch(ResilienceConfig.CB_FX_FRANKFURTER, () -> {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(FRANKFURTER_URL))
                    .timeout(Duration.ofSeconds(4))
                    .header("Accept", "application/json")
                    .header("User-Agent", "TridentSupplyChainERP/1.0")
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200 || response.body() == null || response.body().isBlank()) {
                throw new IllegalStateException("ECB/Frankfurter returned HTTP " + response.statusCode());
            }
            return parseFrankfurterJson(response.body())
                    .orElseThrow(() -> new IllegalStateException("ECB/Frankfurter JSON did not contain valid EUR/USD rates"));
        }, "ECB/Frankfurter");
    }

    @FunctionalInterface
    private interface CheckedRatesSupplier {
        CachedRates get() throws Exception;
    }

    private Optional<CachedRates> executeResilientFetch(String cbName, CheckedRatesSupplier supplier, String label) {
        try {
            CheckedRatesSupplier decorated = supplier;
            if (retryRegistry != null) {
                Retry retry = retryRegistry.retry(ResilienceConfig.RETRY_FX_PROVIDER);
                CheckedRatesSupplier base = decorated;
                decorated = () -> {
                    try {
                        return retry.executeCheckedSupplier(base::get);
                    } catch (Throwable t) {
                        if (t instanceof Exception ex) throw ex;
                        throw new RuntimeException(t);
                    }
                };
            }
            if (circuitBreakerRegistry != null) {
                CircuitBreaker cb = circuitBreakerRegistry.circuitBreaker(cbName);
                CheckedRatesSupplier base = decorated;
                decorated = () -> {
                    try {
                        return cb.executeCheckedSupplier(base::get);
                    } catch (Throwable t) {
                        if (t instanceof Exception ex) throw ex;
                        throw new RuntimeException(t);
                    }
                };
            }
            return Optional.ofNullable(decorated.get());
        } catch (CallNotPermittedException ex) {
            log.warn("[FX] Circuit breaker '{}' is OPEN — fast-failing {} without waiting for timeout.", cbName, label);
        } catch (Exception ex) {
            log.warn("[FX] {} fetch failed ({}); failing over.", label, ex.getMessage());
        }
        return Optional.empty();
    }

    Optional<CachedRates> parseFrankfurterJson(String jsonBody) {
        try {
            JsonNode root = objectMapper.readTree(jsonBody);
            JsonNode ratesNode = root.path("rates");
            if (!ratesNode.has("RON") || !ratesNode.has("USD")) {
                return Optional.empty();
            }

            BigDecimal eurToRon = ratesNode.path("RON").decimalValue();
            if (eurToRon.compareTo(BigDecimal.ZERO) <= 0) {
                return Optional.empty();
            }

            Map<String, BigDecimal> map = new LinkedHashMap<>();
            map.put("RON", BigDecimal.ONE.setScale(6, RoundingMode.HALF_UP));
            map.put("EUR", eurToRon.setScale(6, RoundingMode.HALF_UP));

            ratesNode.fields().forEachRemaining(entry -> {
                String code = entry.getKey().trim().toUpperCase(Locale.ROOT);
                if (!"RON".equals(code) && !"EUR".equals(code)) {
                    BigDecimal eurToCur = entry.getValue().decimalValue();
                    if (eurToCur.compareTo(BigDecimal.ZERO) > 0) {
                        map.put(code, eurToRon.divide(eurToCur, 6, RoundingMode.HALF_UP));
                    }
                }
            });

            LocalDate asOf = root.has("date")
                    ? LocalDate.parse(root.path("date").asText())
                    : LocalDate.now();
            log.info("[FX] Loaded live ECB/Frankfurter rates (as of {}): 1 EUR = {} RON, 1 USD = {} RON ({} currencies)",
                    asOf, map.get("EUR"), map.get("USD"), map.size());
            return Optional.of(new CachedRates(
                    Collections.unmodifiableMap(map),
                    asOf,
                    "ECB / Frankfurter (Live)",
                    true,
                    false,
                    Instant.now()
            ));
        } catch (Exception ex) {
            log.warn("[FX] Failed to parse ECB/Frankfurter JSON: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    private void persistRates(CachedRates rates) {
        FxRateRepository repo = getRepository();
        if (repo == null) return;
        try {
            for (Map.Entry<String, BigDecimal> entry : rates.unitsPerRon().entrySet()) {
                String code = entry.getKey();
                if ("RON".equals(code)) continue;
                Optional<FxRateEntity> existing = repo.findByRateDateAndCurrencyCode(rates.asOfDate(), code);
                if (existing.isPresent()) {
                    FxRateEntity entity = existing.get();
                    entity.updateRate(entry.getValue(), 1, rates.source(), rates.fetchedAt());
                    repo.save(entity);
                } else {
                    repo.save(new FxRateEntity(rates.asOfDate(), code, entry.getValue(), 1, rates.source(), rates.fetchedAt()));
                }
            }
        } catch (Exception ex) {
            log.warn("[FX] Could not persist FX rates to database: {}", ex.getMessage());
        }
    }

    private Optional<CachedRates> loadLatestFromDatabase() {
        FxRateRepository repo = getRepository();
        if (repo == null) return Optional.empty();
        try {
            Optional<LocalDate> latestDateOpt = repo.findLatestRateDate();
            if (latestDateOpt.isEmpty()) return Optional.empty();

            LocalDate latestDate = latestDateOpt.get();
            List<FxRateEntity> rows = repo.findByRateDate(latestDate);
            if (rows.isEmpty()) return Optional.empty();

            Map<String, BigDecimal> map = new LinkedHashMap<>();
            map.put("RON", BigDecimal.ONE.setScale(6, RoundingMode.HALF_UP));
            String lastSource = "Persisted FX";
            Instant lastFetched = Instant.now();
            for (FxRateEntity row : rows) {
                map.put(row.getCurrencyCode(), row.getRateToRon());
                lastSource = row.getSource();
                if (row.getFetchedAt() != null) {
                    lastFetched = row.getFetchedAt();
                }
            }
            if (!map.containsKey("EUR") || !map.containsKey("USD")) {
                return Optional.empty();
            }
            String cachedLabel = lastSource.contains("Cached DB") ? lastSource : lastSource + " (Cached DB)";
            return Optional.of(new CachedRates(
                    Collections.unmodifiableMap(map),
                    latestDate,
                    cachedLabel,
                    false,
                    true,
                    lastFetched
            ));
        } catch (Exception ex) {
            log.warn("[FX] Could not load persisted FX rates from database: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    private FxRateRepository getRepository() {
        return fxRateRepositoryProvider != null ? fxRateRepositoryProvider.getIfAvailable() : null;
    }
}
