package ro.uaic.feaa.sdbis.supplychain.infrastructure.presentation.v1;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.FurnizorRepo;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.NCRRepo;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.StareNCR;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.query.ComandaListItemView;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.query.ComandaQueryService;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.StareComanda;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.port.IStripeConfigPort;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.query.FacturaListItemView;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.query.FacturaQueryService;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.OrdinPlata;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.OrdinPlataRepo;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.StareFactura;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.StareOrdinPlata;
import ro.uaic.feaa.sdbis.supplychain.shared.AuditLogEntry;
import ro.uaic.feaa.sdbis.supplychain.shared.AuditLogRepository;
import ro.uaic.feaa.sdbis.supplychain.shared.fx.ExchangeRateService;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Real-Data Control Tower Dashboard Aggregation Controller (V1).
 * 100% backed by live PostgreSQL repositories, Stripe config port, and DataSource health.
 */
@RestController
@RequestMapping({"/api/v1/dashboard", "/api/dashboard"})
@Tag(name = "Dashboard V1", description = "Control Tower aggregation endpoint backed by real ERP database records")
public class DashboardV1Ctrl {

    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("MMM yy", Locale.ENGLISH);

    private final ComandaQueryService comandaQueryService;
    private final FacturaQueryService facturaQueryService;
    private final OrdinPlataRepo ordinPlataRepo;
    private final FurnizorRepo furnizorRepo;
    private final NCRRepo ncrRepo;
    private final AuditLogRepository auditLogRepo;
    private final IStripeConfigPort stripeConfig;
    private final DataSource dataSource;
    private final ExchangeRateService exchangeRateService;

    public DashboardV1Ctrl(ComandaQueryService comandaQueryService,
                           FacturaQueryService facturaQueryService,
                           OrdinPlataRepo ordinPlataRepo,
                           FurnizorRepo furnizorRepo,
                           NCRRepo ncrRepo,
                           AuditLogRepository auditLogRepo,
                           IStripeConfigPort stripeConfig,
                           DataSource dataSource,
                           ExchangeRateService exchangeRateService) {
        this.comandaQueryService = comandaQueryService;
        this.facturaQueryService = facturaQueryService;
        this.ordinPlataRepo = ordinPlataRepo;
        this.furnizorRepo = furnizorRepo;
        this.ncrRepo = ncrRepo;
        this.auditLogRepo = auditLogRepo;
        this.stripeConfig = stripeConfig;
        this.dataSource = dataSource;
        this.exchangeRateService = exchangeRateService;
    }

    public record DashboardKpis(
            BigDecimal settledVolume,
            Double settledDeltaPct,
            int activeOrdersCount,
            int ordersInRangeCount,
            Double ordersDeltaPct,
            Double paymentSuccessRatePct,
            int settledPaymentsCount,
            int failedPaymentsCount,
            BigDecimal averageOrderValue,
            int operationalAlertsCount,
            int pendingApprovalOrders,
            int openNcrsCount,
            int overdueInvoicesCount
    ) {}

    public record TimeSeriesPoint(
            String bucketKey,
            String label,
            int ordersCount,
            BigDecimal ordersVolume,
            BigDecimal settledVolume
    ) {}

    public record StatusDistributionItem(
            String status,
            int count,
            BigDecimal totalValue
    ) {}

    public record ActionQueueItem(
            String id,
            String kind,
            String reference,
            String subtitle,
            String status,
            BigDecimal amount,
            String currency,
            String href
    ) {}

    public record ActivityEventItem(
            UUID id,
            Instant timestamp,
            String action,
            String summary
    ) {}

    public record SystemHealthSnapshot(
            boolean databaseUp,
            long dbLatencyMs,
            long apiLatencyMs,
            String stripeMode,
            boolean stripeSecretConfigured,
            boolean stripeWebhookConfigured,
            long totalOrders,
            long totalPaymentOrders,
            long totalInvoices,
            long totalSuppliers,
            long totalAuditLogs
    ) {}

    public record DashboardSummaryResponse(
            String range,
            String reportingCurrency,
            String fxSource,
            LocalDate fxAsOfDate,
            boolean fxLive,
            boolean fxStale,
            Instant fxFetchedAt,
            List<String> supportedCurrencies,
            Map<String, BigDecimal> fxRates,
            LocalDate fromDate,
            LocalDate toDate,
            DashboardKpis kpis,
            List<TimeSeriesPoint> timeSeries,
            List<StatusDistributionItem> statusDistribution,
            List<ActionQueueItem> actionQueue,
            List<ActivityEventItem> recentActivity,
            SystemHealthSnapshot systemHealth
    ) {}

    @GetMapping("/summary")
    @PreAuthorize("isAuthenticated()")
    @Transactional(readOnly = true)
    @Operation(summary = "Agregare reala multi-valuta cu conversie FX, KPI-uri, serii temporale, distributie statusuri, action queue si system health")
    public ResponseEntity<DashboardSummaryResponse> getSummary(
            @RequestParam(defaultValue = "30d") String range,
            @RequestParam(defaultValue = "RON") String currency) {
        long startedNs = System.nanoTime();
        String reportingCurrency = exchangeRateService.normalize(currency);
        ExchangeRateService.FxSnapshot fxSnapshot = exchangeRateService.getSnapshot(reportingCurrency);
        String normalizedRange = switch (range.toLowerCase(Locale.ROOT)) {
            case "7d" -> "7d";
            case "12m" -> "12m";
            default -> "30d";
        };

        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate fromDate;
        LocalDate prevFromDate;
        LocalDate prevToDate;

        if ("7d".equals(normalizedRange)) {
            fromDate = today.minusDays(6);
            prevToDate = fromDate.minusDays(1);
            prevFromDate = prevToDate.minusDays(6);
        } else if ("12m".equals(normalizedRange)) {
            fromDate = today.withDayOfMonth(1).minusMonths(11);
            prevToDate = fromDate.minusDays(1);
            prevFromDate = prevToDate.withDayOfMonth(1).minusMonths(11);
        } else {
            fromDate = today.minusDays(29);
            prevToDate = fromDate.minusDays(1);
            prevFromDate = prevToDate.minusDays(29);
        }

        // Load real persisted records
        List<ComandaListItemView> allOrders = comandaQueryService.listeazaComenzi(null, null, 0, 2000);
        List<FacturaListItemView> allInvoices = facturaQueryService.listeazaFacturi(null, null, null, 0, 2000);
        List<OrdinPlata> allPayments = ordinPlataRepo.findAll();
        Map<StareNCR, Long> ncrCounts = ncrRepo.countGroupByStare();

        // 1. Orders KPIs & Status Distribution
        int activeOrdersCount = 0;
        int ordersInRange = 0;
        int ordersInPrevRange = 0;
        BigDecimal ordersVolumeInRange = BigDecimal.ZERO;
        int pendingApprovalOrders = 0;

        Map<String, Integer> statusCountMap = new LinkedHashMap<>();
        Map<String, BigDecimal> statusValueMap = new LinkedHashMap<>();
        for (StareComanda st : StareComanda.values()) {
            statusCountMap.put(st.name(), 0);
            statusValueMap.put(st.name(), BigDecimal.ZERO);
        }

        for (ComandaListItemView o : allOrders) {
            String stName = o.stareComanda() != null ? o.stareComanda().name() : "Unknown";
            BigDecimal rawVal = o.valoareTotalaEstimata() != null ? o.valoareTotalaEstimata() : BigDecimal.ZERO;
            BigDecimal convertedVal = exchangeRateService.convert(rawVal, o.moneda(), reportingCurrency, o.dataComanda());

            statusCountMap.merge(stName, 1, Integer::sum);
            statusValueMap.merge(stName, convertedVal, BigDecimal::add);

            if (o.stareComanda() == StareComanda.Solicitat) {
                pendingApprovalOrders++;
            }
            if (o.stareComanda() != StareComanda.Inchis
                    && o.stareComanda() != StareComanda.Anulat
                    && o.stareComanda() != StareComanda.Refuzat) {
                activeOrdersCount++;
            }

            LocalDate d = o.dataComanda();
            if (d != null) {
                if (!d.isBefore(fromDate) && !d.isAfter(today)) {
                    ordersInRange++;
                    ordersVolumeInRange = ordersVolumeInRange.add(convertedVal);
                } else if (!d.isBefore(prevFromDate) && !d.isAfter(prevToDate)) {
                    ordersInPrevRange++;
                }
            }
        }

        // 2. Payments KPIs (real OrdinPlata Executat vs RespinsDeBanca, converted to reportingCurrency)
        BigDecimal settledCurrent = BigDecimal.ZERO;
        BigDecimal settledPrevious = BigDecimal.ZERO;
        int settledCount = 0;
        int settledInRangeCount = 0;
        int failedCount = 0;

        for (OrdinPlata op : allPayments) {
            Instant refInstant = op.getDataExecutie() != null ? op.getDataExecutie() : op.getCreatedAt();
            LocalDate opDate = refInstant != null ? refInstant.atZone(ZoneOffset.UTC).toLocalDate() : null;
            BigDecimal rawVal = op.getSuma() != null && op.getSuma().getValoare() != null
                    ? op.getSuma().getValoare()
                    : BigDecimal.ZERO;
            String opCurrency = op.getSuma() != null && op.getSuma().getMoneda() != null
                    ? op.getSuma().getMoneda().getCurrencyCode()
                    : "RON";
            BigDecimal convertedVal = exchangeRateService.convert(rawVal, opCurrency, reportingCurrency);

            if (op.getStareOrdin() == StareOrdinPlata.Executat) {
                settledCount++;
                if (opDate != null && !opDate.isBefore(fromDate) && !opDate.isAfter(today)) {
                    settledCurrent = settledCurrent.add(convertedVal);
                    settledInRangeCount++;
                } else if (opDate != null && !opDate.isBefore(prevFromDate) && !opDate.isAfter(prevToDate)) {
                    settledPrevious = settledPrevious.add(convertedVal);
                }
            } else if (op.getStareOrdin() == StareOrdinPlata.RespinsDeBanca) {
                failedCount++;
            }
        }

        BigDecimal aov = settledInRangeCount > 0
                ? settledCurrent.divide(BigDecimal.valueOf(settledInRangeCount), 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        int totalFinalizedPayments = settledCount + failedCount;
        Double paymentSuccessRatePct = totalFinalizedPayments > 0
                ? BigDecimal.valueOf((settledCount * 100.0) / totalFinalizedPayments)
                        .setScale(1, RoundingMode.HALF_UP).doubleValue()
                : null;

        // 3. Operational Alerts (Pending orders + Failed payments + Open NCRs + Overdue unpaid invoices)
        int openNcrsCount = (int) (ncrCounts.getOrDefault(StareNCR.Deschis, 0L)
                + ncrCounts.getOrDefault(StareNCR.InAnalizaCauzei, 0L)
                + ncrCounts.getOrDefault(StareNCR.ActiuneCorectivaInCurs, 0L)
                + ncrCounts.getOrDefault(StareNCR.Escaladat, 0L));

        int overdueInvoicesCount = 0;
        for (FacturaListItemView f : allInvoices) {
            if (f.stareFactura() != StareFactura.Platita
                    && f.stareFactura() != StareFactura.Anulata
                    && f.dataScadenta() != null
                    && f.dataScadenta().isBefore(today)) {
                overdueInvoicesCount++;
            }
        }

        int operationalAlerts = pendingApprovalOrders + failedCount + openNcrsCount + overdueInvoicesCount;

        DashboardKpis kpis = new DashboardKpis(
                settledCurrent.setScale(2, RoundingMode.HALF_UP),
                computeDeltaPct(settledCurrent, settledPrevious),
                activeOrdersCount,
                ordersInRange,
                computeDeltaPct(BigDecimal.valueOf(ordersInRange), BigDecimal.valueOf(ordersInPrevRange)),
                paymentSuccessRatePct,
                settledCount,
                failedCount,
                aov,
                operationalAlerts,
                pendingApprovalOrders,
                openNcrsCount,
                overdueInvoicesCount
        );

        // 4. Time Series Aggregation (real daily or monthly buckets, FX-converted to reportingCurrency)
        List<TimeSeriesPoint> timeSeries = buildTimeSeries(normalizedRange, reportingCurrency, fromDate, today, allOrders, allPayments);

        // 5. Status Distribution (only non-zero statuses, sorted by count desc)
        List<StatusDistributionItem> statusDistribution = statusCountMap.entrySet().stream()
                .filter(e -> e.getValue() > 0)
                .map(e -> new StatusDistributionItem(
                        e.getKey(),
                        e.getValue(),
                        statusValueMap.getOrDefault(e.getKey(), BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)))
                .sorted(Comparator.comparingInt(StatusDistributionItem::count).reversed())
                .toList();

        // 6. Action Queue (real urgent items across Orders, Payments, Invoices)
        List<ActionQueueItem> actionQueue = buildActionQueue(allOrders, allPayments, allInvoices);

        // 7. Recent Activity (last 8 real audit events)
        List<AuditLogEntry> auditEntries = auditLogRepo.findAllByOrderByTimestampDesc(PageRequest.of(0, 8)).getContent();
        List<ActivityEventItem> recentActivity = auditEntries.stream()
                .map(a -> new ActivityEventItem(a.getId(), a.getTimestamp(), a.getActiune(), a.getObiect()))
                .toList();

        // 8. System Health (strictly for ROLE_ADMIN)
        SystemHealthSnapshot health = null;
        if (isCurrentUserAdmin()) {
            long dbStartNs = System.nanoTime();
            boolean dbUp = false;
            try (Connection conn = dataSource.getConnection()) {
                dbUp = conn.isValid(2);
            } catch (Exception ignored) {
                dbUp = false;
            }
            long dbLatencyMs = Math.max(1, (System.nanoTime() - dbStartNs) / 1_000_000L);
            long apiLatencyMs = Math.max(1, (System.nanoTime() - startedNs) / 1_000_000L);

            String apiKey = stripeConfig.getApiKey();
            String stripeMode = resolveStripeKeyMode(apiKey);
            boolean stripeSecretConfigured = "test".equals(stripeMode) || "live".equals(stripeMode);
            String whSecret = stripeConfig.getWebhookSecret();
            boolean stripeWebhookConfigured = whSecret != null && whSecret.startsWith("whsec_") && !whSecret.contains("mock_");

            health = new SystemHealthSnapshot(
                    dbUp,
                    dbLatencyMs,
                    apiLatencyMs,
                    stripeMode,
                    stripeSecretConfigured,
                    stripeWebhookConfigured,
                    allOrders.size(),
                    allPayments.size(),
                    allInvoices.size(),
                    furnizorRepo.findAll().size(),
                    auditLogRepo.count()
            );
        }

        return ResponseEntity.ok(new DashboardSummaryResponse(
                normalizedRange,
                reportingCurrency,
                fxSnapshot.source(),
                fxSnapshot.asOfDate(),
                fxSnapshot.live(),
                fxSnapshot.stale(),
                fxSnapshot.fetchedAt(),
                fxSnapshot.supportedCurrencies(),
                fxSnapshot.ratesToBase(),
                fromDate,
                today,
                kpis,
                timeSeries,
                statusDistribution,
                actionQueue,
                recentActivity,
                health
        ));
    }

    private List<TimeSeriesPoint> buildTimeSeries(
            String range,
            String reportingCurrency,
            LocalDate fromDate,
            LocalDate today,
            List<ComandaListItemView> orders,
            List<OrdinPlata> payments) {
        Map<String, Integer> orderCounts = new LinkedHashMap<>();
        Map<String, BigDecimal> orderVolumes = new LinkedHashMap<>();
        Map<String, BigDecimal> settledVolumes = new LinkedHashMap<>();
        Map<String, String> labels = new LinkedHashMap<>();

        boolean monthly = "12m".equals(range);
        if (monthly) {
            YearMonth ym = YearMonth.from(fromDate);
            YearMonth endYm = YearMonth.from(today);
            while (!ym.isAfter(endYm)) {
                String key = ym.toString();
                orderCounts.put(key, 0);
                orderVolumes.put(key, BigDecimal.ZERO);
                settledVolumes.put(key, BigDecimal.ZERO);
                labels.put(key, ym.format(MONTH_FMT));
                ym = ym.plusMonths(1);
            }
        } else {
            LocalDate cur = fromDate;
            while (!cur.isAfter(today)) {
                String key = cur.toString();
                orderCounts.put(key, 0);
                orderVolumes.put(key, BigDecimal.ZERO);
                settledVolumes.put(key, BigDecimal.ZERO);
                labels.put(key, cur.format(DAY_FMT));
                cur = cur.plusDays(1);
            }
        }

        for (ComandaListItemView o : orders) {
            LocalDate d = o.dataComanda();
            if (d == null || d.isBefore(fromDate) || d.isAfter(today)) continue;
            String key = monthly ? YearMonth.from(d).toString() : d.toString();
            if (orderCounts.containsKey(key)) {
                orderCounts.merge(key, 1, Integer::sum);
                BigDecimal rawVal = o.valoareTotalaEstimata() != null ? o.valoareTotalaEstimata() : BigDecimal.ZERO;
                BigDecimal val = exchangeRateService.convert(rawVal, o.moneda(), reportingCurrency, d);
                orderVolumes.merge(key, val, BigDecimal::add);
            }
        }

        for (OrdinPlata op : payments) {
            if (op.getStareOrdin() != StareOrdinPlata.Executat) continue;
            Instant ts = op.getDataExecutie() != null ? op.getDataExecutie() : op.getCreatedAt();
            if (ts == null) continue;
            LocalDate d = ts.atZone(ZoneOffset.UTC).toLocalDate();
            if (d.isBefore(fromDate) || d.isAfter(today)) continue;
            String key = monthly ? YearMonth.from(d).toString() : d.toString();
            if (settledVolumes.containsKey(key) && op.getSuma() != null && op.getSuma().getValoare() != null) {
                String opCur = op.getSuma().getMoneda() != null ? op.getSuma().getMoneda().getCurrencyCode() : "RON";
                BigDecimal converted = exchangeRateService.convert(op.getSuma().getValoare(), opCur, reportingCurrency, d);
                settledVolumes.merge(key, converted, BigDecimal::add);
            }
        }

        List<TimeSeriesPoint> points = new ArrayList<>(orderCounts.size());
        for (String key : orderCounts.keySet()) {
            points.add(new TimeSeriesPoint(
                    key,
                    labels.get(key),
                    orderCounts.get(key),
                    orderVolumes.get(key).setScale(2, RoundingMode.HALF_UP),
                    settledVolumes.get(key).setScale(2, RoundingMode.HALF_UP)
            ));
        }
        return points;
    }

    private List<ActionQueueItem> buildActionQueue(
            List<ComandaListItemView> orders,
            List<OrdinPlata> payments,
            List<FacturaListItemView> invoices) {
        List<ActionQueueItem> items = new ArrayList<>();

        // 1. Failed or Ready-for-Stripe Payment Orders
        payments.stream()
                .filter(op -> op.getStareOrdin() == StareOrdinPlata.RespinsDeBanca
                        || op.getStareOrdin() == StareOrdinPlata.Aprobat)
                .limit(3)
                .forEach(op -> {
                    String rawId = op.getIdOrdin().toString();
                    String shortSuffix = rawId.length() >= 6
                            ? rawId.substring(rawId.length() - 6).toUpperCase(Locale.ROOT)
                            : rawId.toUpperCase(Locale.ROOT);
                    String subtitle = op.getStareOrdin() == StareOrdinPlata.RespinsDeBanca
                            ? "Bank / Stripe settlement rejected — retry required"
                            : "Approved payment ready for Stripe settlement";
                    items.add(new ActionQueueItem(
                            rawId,
                            "PAYMENT",
                            "OP-" + shortSuffix,
                            subtitle,
                            op.getStareOrdin().name(),
                            op.getSuma() != null ? op.getSuma().getValoare() : BigDecimal.ZERO,
                            op.getSuma() != null ? op.getSuma().getMoneda().getCurrencyCode() : "EUR",
                            "/finance/payment-orders?orderId=" + rawId + "&action=pay"
                    ));
                });

        // 2. Pending Approval Purchase Orders
        orders.stream()
                .filter(o -> o.stareComanda() == StareComanda.Solicitat)
                .limit(3)
                .forEach(o -> items.add(new ActionQueueItem(
                        o.id().toString(),
                        "ORDER",
                        o.numarComanda(),
                        (o.depozit() != null ? o.depozit() : "Warehouse") + " • Pending approval",
                        o.stareComanda().name(),
                        o.valoareTotalaEstimata() != null ? o.valoareTotalaEstimata() : BigDecimal.ZERO,
                        o.moneda() != null ? o.moneda() : "RON",
                        "/procurement/orders/" + o.id()
                )));

        // 3. Invoices awaiting 3-Way Match
        invoices.stream()
                .filter(f -> f.stareFactura() == StareFactura.Inregistrata
                        || f.stareFactura() == StareFactura.Blocata)
                .limit(2)
                .forEach(f -> items.add(new ActionQueueItem(
                        f.id().toString(),
                        "INVOICE",
                        f.serieSiNumar(),
                        "Due " + (f.dataScadenta() != null ? f.dataScadenta() : "N/A") + " • 3-Way Match required",
                        f.stareFactura().name(),
                        f.valoareTotala() != null ? f.valoareTotala() : BigDecimal.ZERO,
                        f.moneda() != null ? f.moneda() : "RON",
                        "/finance/reconciliation-3way?facturaId=" + f.id()
                )));

        return items;
    }

    private Double computeDeltaPct(BigDecimal current, BigDecimal previous) {
        if (previous == null || previous.compareTo(BigDecimal.ZERO) == 0) {
            return current != null && current.compareTo(BigDecimal.ZERO) > 0 ? 100.0 : 0.0;
        }
        return current.subtract(previous)
                .multiply(BigDecimal.valueOf(100))
                .divide(previous, 1, RoundingMode.HALF_UP)
                .doubleValue();
    }

    private boolean isCurrentUserAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) return false;
        return auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    private String resolveStripeKeyMode(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) return "missing";
        if (apiKey.contains("mock_")) return "mock";
        if (apiKey.startsWith("sk_test_") || apiKey.startsWith("rk_test_")) return "test";
        if (apiKey.startsWith("sk_live_") || apiKey.startsWith("rk_live_")) return "live";
        return "invalid";
    }
}
