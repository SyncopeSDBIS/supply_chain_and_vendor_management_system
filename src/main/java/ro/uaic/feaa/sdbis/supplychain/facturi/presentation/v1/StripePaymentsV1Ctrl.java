package ro.uaic.feaa.sdbis.supplychain.facturi.presentation.v1;

import com.stripe.exception.StripeException;
import com.stripe.model.PaymentIntent;
import com.stripe.net.RequestOptions;
import com.stripe.param.PaymentIntentCreateParams;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryRegistry;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.FacturaApplicationService;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.RespingereBancaCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.port.IStripeConfigPort;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.OrdinPlata;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.OrdinPlataRepo;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.StareOrdinPlata;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.Suma;
import ro.uaic.feaa.sdbis.supplychain.shared.IJurnalAudit;
import ro.uaic.feaa.sdbis.supplychain.shared.fx.ExchangeRateService;
import ro.uaic.feaa.sdbis.supplychain.shared.resilience.ResilienceConfig;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Interactive Stripe Elements PaymentIntent Controller (V1 + alias /api/payments).
 * Calculates amounts exclusively on the server from persisted OrdinPlata entities,
 * returns clientSecret for Stripe Payment Element, and supports direct status sync fallback.
 */
@RestController
@RequestMapping({"/api/v1/payments", "/api/payments"})
@Tag(name = "Stripe Payments", description = "Checkout interactiv Stripe PaymentIntent, verificare status si diagnostic chei")
public class StripePaymentsV1Ctrl {

    private static final Logger log = LoggerFactory.getLogger(StripePaymentsV1Ctrl.class);

    private final OrdinPlataRepo ordinRepo;
    private final FacturaApplicationService facturaService;
    private final IStripeConfigPort stripeConfig;
    private final IJurnalAudit jurnalAudit;
    private final TransactionTemplate transactionTemplate;
    private final ExchangeRateService exchangeRateService;
    private final CircuitBreakerRegistry circuitBreakerRegistry;
    private final RetryRegistry retryRegistry;

    public StripePaymentsV1Ctrl(OrdinPlataRepo ordinRepo,
                                FacturaApplicationService facturaService,
                                IStripeConfigPort stripeConfig,
                                IJurnalAudit jurnalAudit) {
        this(ordinRepo, facturaService, stripeConfig, jurnalAudit, null, null, null, null);
    }

    @Autowired
    public StripePaymentsV1Ctrl(OrdinPlataRepo ordinRepo,
                                FacturaApplicationService facturaService,
                                IStripeConfigPort stripeConfig,
                                IJurnalAudit jurnalAudit,
                                @Autowired(required = false) PlatformTransactionManager transactionManager,
                                @Autowired(required = false) ExchangeRateService exchangeRateService,
                                @Autowired(required = false) CircuitBreakerRegistry circuitBreakerRegistry,
                                @Autowired(required = false) RetryRegistry retryRegistry) {
        this.ordinRepo = ordinRepo;
        this.facturaService = facturaService;
        this.stripeConfig = stripeConfig;
        this.jurnalAudit = jurnalAudit;
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
        this.exchangeRateService = exchangeRateService;
        this.circuitBreakerRegistry = circuitBreakerRegistry;
        this.retryRegistry = retryRegistry;
    }

    public record CreateIntentRequest(@NotNull(message = "ordinPlataId este obligatoriu") UUID ordinPlataId) {}

    public record CreateIntentResponse(
            String clientSecret,
            String paymentIntentId,
            long amountMinorUnits,
            BigDecimal amount,
            String currency,
            UUID ordinPlataId,
            UUID facturaId,
            String status
    ) {}

    public record PaymentStatusResponse(
            String paymentIntentId,
            String stripeStatus,
            UUID ordinPlataId,
            String ordinStatus,
            long amountMinorUnits,
            String currency,
            boolean syncedToDatabase,
            String lastPaymentError
    ) {}

    public record StripeConfigStatusResponse(
            boolean secretKeyConfigured,
            String secretKeyMode,
            boolean webhookSecretConfigured,
            boolean simulationMode,
            String defaultCurrency,
            String webhookPath
    ) {}

    @GetMapping("/config")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Verifica starea configurarii cheilor Stripe (fara a expune secrete)")
    public ResponseEntity<StripeConfigStatusResponse> getConfigStatus() {
        String apiKey = stripeConfig.getApiKey();
        String webhookSecret = stripeConfig.getWebhookSecret();

        String mode = resolveKeyMode(apiKey);
        boolean secretConfigured = "test".equals(mode) || "live".equals(mode);
        boolean webhookConfigured = webhookSecret != null
                && !webhookSecret.isBlank()
                && !webhookSecret.contains("mock_")
                && webhookSecret.startsWith("whsec_");

        return ResponseEntity.ok(new StripeConfigStatusResponse(
                secretConfigured,
                mode,
                webhookConfigured,
                stripeConfig.isSimulationMode(),
                stripeConfig.getCurrency(),
                "/api/webhooks/stripe"
        ));
    }

    @PostMapping("/create-intent")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Creeaza sau recupereaza un Stripe PaymentIntent pentru un OrdinPlata (suma calculata exclusiv pe server)")
    public ResponseEntity<CreateIntentResponse> createPaymentIntent(@Valid @RequestBody CreateIntentRequest req) {
        String apiKey = requireRealSecretKey();

        // Phase 1: Short read-only DB lookup (releases HikariCP connection before Stripe HTTP I/O)
        record OrderSnapshot(UUID idOrdin, UUID facturaId, BigDecimal amount, long amountMinorUnits,
                             String currencyCode, String existingRef, Long version) {}

        OrderSnapshot snapshot = executeInTransaction(true, () -> {
            OrdinPlata ordin = ordinRepo.findById(req.ordinPlataId())
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND, "Ordinul de plata nu a fost gasit: " + req.ordinPlataId()));

            if (ordin.getStareOrdin() == StareOrdinPlata.Executat) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Ordinul de plata este deja achitat (Executat).");
            }
            if (ordin.getStareOrdin() == StareOrdinPlata.Anulat) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Nu se poate initia plata pentru un ordin anulat.");
            }

            Currency moneda = ordin.getSuma().getMoneda();
            int fractionDigits = Math.max(0, moneda.getDefaultFractionDigits());
            long minorUnits = ordin.getSuma().getValoare()
                    .movePointRight(fractionDigits)
                    .setScale(0, RoundingMode.HALF_UP)
                    .longValueExact();
            if (minorUnits <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Suma ordinului trebuie sa fie pozitiva.");
            }
            return new OrderSnapshot(
                    ordin.getIdOrdin(),
                    ordin.getFacturaId(),
                    ordin.getSuma().getValoare(),
                    minorUnits,
                    moneda.getCurrencyCode().toLowerCase(),
                    ordin.getReferintaBancara(),
                    ordin.getVersion()
            );
        });

        String currentUser = resolveCurrentUsername();

        // Phase 2: External Stripe HTTP calls executed OUTSIDE any DB transaction
        try {
            RequestOptions retrieveOptions = RequestOptions.builder()
                    .setApiKey(apiKey)
                    .setConnectTimeout(5_000)
                    .setReadTimeout(10_000)
                    .build();

            if (snapshot.existingRef() != null && snapshot.existingRef().startsWith("pi_")
                    && !snapshot.existingRef().startsWith("pi_sandbox_")) {
                try {
                    PaymentIntent existing = PaymentIntent.retrieve(snapshot.existingRef(), retrieveOptions);
                    if (existing != null && !"succeeded".equals(existing.getStatus())
                            && !"canceled".equals(existing.getStatus())
                            && existing.getClientSecret() != null) {
                        return ResponseEntity.ok(new CreateIntentResponse(
                                existing.getClientSecret(),
                                existing.getId(),
                                existing.getAmount(),
                                snapshot.amount(),
                                existing.getCurrency(),
                                snapshot.idOrdin(),
                                snapshot.facturaId(),
                                existing.getStatus()
                        ));
                    }
                } catch (StripeException ex) {
                    log.warn("[Stripe] Could not retrieve existing PaymentIntent {}: {}",
                            snapshot.existingRef(), ex.getMessage());
                }
            }

            PaymentIntentCreateParams params = PaymentIntentCreateParams.builder()
                    .setAmount(snapshot.amountMinorUnits())
                    .setCurrency(snapshot.currencyCode())
                    .setAutomaticPaymentMethods(
                            PaymentIntentCreateParams.AutomaticPaymentMethods.builder()
                                    .setEnabled(true)
                                    .build()
                    )
                    .putMetadata("idOrdin", snapshot.idOrdin().toString())
                    .putMetadata("facturaId", snapshot.facturaId().toString())
                    .putMetadata("userId", currentUser)
                    .setDescription("Trident ERP - Ordin Plata " + snapshot.idOrdin())
                    .build();

            RequestOptions createOptions = RequestOptions.builder()
                    .setApiKey(apiKey)
                    .setConnectTimeout(5_000)
                    .setReadTimeout(10_000)
                    .setIdempotencyKey("pi-elements-" + snapshot.idOrdin() + "-" + snapshot.version())
                    .build();

            PaymentIntent intent = executeResilientStripeCall(() -> PaymentIntent.create(params, createOptions));

            // Phase 3: Short write DB transaction to persist PaymentIntent reference & transition state
            executeInTransaction(false, () -> {
                OrdinPlata ordin = ordinRepo.findById(snapshot.idOrdin())
                        .orElseThrow(() -> new ResponseStatusException(
                                HttpStatus.NOT_FOUND, "Ordinul de plata nu a fost gasit: " + snapshot.idOrdin()));
                if (ordin.getStareOrdin() == StareOrdinPlata.Aprobat
                        || ordin.getStareOrdin() == StareOrdinPlata.Creat
                        || ordin.getStareOrdin() == StareOrdinPlata.RespinsDeBanca) {
                    Suma prag = resolveApprovalThreshold(ordin.getSuma().getMoneda());
                    ordin.transmiteLaBanca(prag);
                }
                ordin.ataseazaReferintaBancara(intent.getId());
                ordinRepo.save(ordin);
                return null;
            });

            jurnalAudit.inregistreazaAcces("STRIPE_PAYMENT_INTENT_CREATED",
                    "Ordin: " + snapshot.idOrdin() + " | PI: " + intent.getId()
                            + " | Suma: " + snapshot.amount() + " " + snapshot.currencyCode().toUpperCase());

            return ResponseEntity.ok(new CreateIntentResponse(
                    intent.getClientSecret(),
                    intent.getId(),
                    intent.getAmount(),
                    snapshot.amount(),
                    intent.getCurrency(),
                    snapshot.idOrdin(),
                    snapshot.facturaId(),
                    intent.getStatus()
            ));
        } catch (CallNotPermittedException ex) {
            log.warn("[Stripe] Circuit breaker OPEN — fast-failing PaymentIntent creation for order {}", snapshot.idOrdin());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Stripe Payments Gateway is temporarily unavailable (circuit breaker open). Please retry shortly.", ex);
        } catch (IllegalStateException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, ex.getMessage(), ex);
        } catch (StripeException ex) {
            log.error("[Stripe] Eroare creare PaymentIntent pentru ordinul {}: {}", snapshot.idOrdin(), ex.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Stripe API error: " + (ex.getUserMessage() != null ? ex.getUserMessage() : ex.getMessage()), ex);
        }
    }

    private <T> T executeInTransaction(boolean readOnly, Supplier<T> action) {
        if (transactionTemplate == null) {
            return action.get();
        }
        TransactionTemplate tpl = new TransactionTemplate(transactionTemplate.getTransactionManager());
        tpl.setReadOnly(readOnly);
        return tpl.execute(status -> action.get());
    }

    @PostMapping("/{paymentIntentId}/sync")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Synchronize Stripe PaymentIntent state to the database (canonical non-safe POST)")
    public ResponseEntity<PaymentStatusResponse> syncPaymentStatusPost(@PathVariable String paymentIntentId) {
        return ResponseEntity.ok(inspectOrSyncPaymentIntent(paymentIntentId, true));
    }

    @GetMapping("/status/{paymentIntentId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Query Stripe PaymentIntent status (pass sync=false for strict read-only; prefer POST /{id}/sync for mutations)")
    public ResponseEntity<PaymentStatusResponse> syncPaymentStatus(
            @PathVariable String paymentIntentId,
            @RequestParam(defaultValue = "true") boolean sync) {
        return ResponseEntity.ok(inspectOrSyncPaymentIntent(paymentIntentId, sync));
    }

    private PaymentStatusResponse inspectOrSyncPaymentIntent(String paymentIntentId, boolean performDbSync) {
        if (paymentIntentId == null || !paymentIntentId.startsWith("pi_")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid paymentIntentId (must start with 'pi_').");
        }
        String apiKey = requireRealSecretKey();

        try {
            RequestOptions options = RequestOptions.builder()
                    .setApiKey(apiKey)
                    .setConnectTimeout(5_000)
                    .setReadTimeout(10_000)
                    .build();

            PaymentIntent intent = PaymentIntent.retrieve(paymentIntentId, options);
            String stripeStatus = intent.getStatus();
            String lastError = intent.getLastPaymentError() != null ? intent.getLastPaymentError().getMessage() : null;

            UUID ordinId = null;
            if (intent.getMetadata() != null && intent.getMetadata().containsKey("idOrdin")) {
                ordinId = UUID.fromString(intent.getMetadata().get("idOrdin"));
            }

            boolean synced = false;
            String ordinStatus = "UNKNOWN";

            if (ordinId != null) {
                OrdinPlata ordin = ordinRepo.findById(ordinId).orElse(null);
                if (ordin != null) {
                    if (performDbSync) {
                        if ("succeeded".equalsIgnoreCase(stripeStatus)
                                && ordin.getStareOrdin() == StareOrdinPlata.TransmisLaBanca) {
                            facturaService.inregistreazaExecutiePlata(ordinId, intent.getAmount(), intent.getCurrency());
                            synced = true;
                            ordin = ordinRepo.findById(ordinId).orElse(ordin);
                        } else if ("canceled".equalsIgnoreCase(stripeStatus)
                                && ordin.getStareOrdin() == StareOrdinPlata.TransmisLaBanca) {
                            facturaService.respingeDeBanca(new RespingereBancaCommand(
                                    ordinId, lastError != null ? lastError : "PaymentIntent canceled in Stripe"));
                            synced = true;
                            ordin = ordinRepo.findById(ordinId).orElse(ordin);
                        }
                    }
                    ordinStatus = ordin.getStareOrdin().name();
                }
            }

            return new PaymentStatusResponse(
                    intent.getId(),
                    stripeStatus,
                    ordinId,
                    ordinStatus,
                    intent.getAmount() != null ? intent.getAmount() : 0L,
                    intent.getCurrency(),
                    synced,
                    lastError
            );
        } catch (StripeException ex) {
            log.error("[Stripe] Error retrieving status for {}: {}", paymentIntentId, ex.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Stripe status error: " + (ex.getUserMessage() != null ? ex.getUserMessage() : ex.getMessage()), ex);
        }
    }

    private String requireRealSecretKey() {
        String apiKey = stripeConfig.getApiKey();
        String mode = resolveKeyMode(apiKey);
        if (!"test".equals(mode) && !"live".equals(mode)) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "STRIPE_API_KEY nu este configurat cu o cheie Stripe reala (sk_test_... / sk_live_...). "
                            + "Seteaza STRIPE_API_KEY in .env si reporneste containerul app.");
        }
        return apiKey.trim();
    }

    @FunctionalInterface
    private interface StripeCall<T> {
        T execute() throws StripeException;
    }

    private <T> T executeResilientStripeCall(StripeCall<T> call) throws StripeException {
        try {
            StripeCall<T> decorated = call;
            if (retryRegistry != null) {
                Retry retry = retryRegistry.retry(ResilienceConfig.RETRY_STRIPE_GATEWAY);
                StripeCall<T> base = decorated;
                decorated = () -> {
                    try {
                        return retry.executeCheckedSupplier(base::execute);
                    } catch (StripeException se) {
                        throw se;
                    } catch (Throwable t) {
                        if (t instanceof RuntimeException re) throw re;
                        throw new RuntimeException(t);
                    }
                };
            }
            if (circuitBreakerRegistry != null) {
                CircuitBreaker cb = circuitBreakerRegistry.circuitBreaker(ResilienceConfig.CB_STRIPE_GATEWAY);
                StripeCall<T> base = decorated;
                return cb.executeCheckedSupplier(base::execute);
            }
            return decorated.execute();
        } catch (StripeException | CallNotPermittedException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    private Suma resolveApprovalThreshold(Currency targetCurrency) {
        if (targetCurrency == null) {
            return OrdinPlata.PRAG_APROBARE_DEFAULT;
        }
        String code = targetCurrency.getCurrencyCode();
        if ("EUR".equalsIgnoreCase(code) || exchangeRateService == null) {
            return Suma.of(
                    OrdinPlata.PRAG_APROBARE_DEFAULT.getValoare(), code);
        }
        BigDecimal converted = exchangeRateService.convert(
                OrdinPlata.PRAG_APROBARE_DEFAULT.getValoare(), "EUR", code);
        return new Suma(converted, targetCurrency);
    }

    private String resolveKeyMode(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) return "missing";
        if (apiKey.contains("mock_")) return "mock";
        if (apiKey.startsWith("sk_test_") || apiKey.startsWith("rk_test_")) return "test";
        if (apiKey.startsWith("sk_live_") || apiKey.startsWith("rk_live_")) return "live";
        return "invalid";
    }

    private String resolveCurrentUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return (auth != null && auth.getName() != null) ? auth.getName() : "system";
    }
}
