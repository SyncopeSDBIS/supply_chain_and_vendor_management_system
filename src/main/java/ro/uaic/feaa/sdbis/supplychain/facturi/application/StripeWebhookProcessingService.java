package ro.uaic.feaa.sdbis.supplychain.facturi.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.model.Charge;
import com.stripe.model.Event;
import com.stripe.model.PaymentIntent;
import com.stripe.model.StripeObject;
import com.stripe.net.Webhook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.RespingereBancaCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.dto.WebhookProcessingResultDTO;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.port.IStripeConfigPort;
import ro.uaic.feaa.sdbis.supplychain.shared.IJurnalAudit;
import ro.uaic.feaa.sdbis.supplychain.shared.InboxRepo;
import ro.uaic.feaa.sdbis.supplychain.shared.annotation.ApplicationService;

import java.nio.charset.StandardCharsets;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Serviciu de aplicatie dedicat procesarii securizate si robuste a
 * webhook-urilor bancare Stripe (ADR-010).
 * Garanteaza:
 * - Verificarea criptografica a semnaturii Stripe-Signature cu toleranta la
 * replay attacks de 300s
 * - Deduplicarea si executia idempotenta prin Transactional Inbox
 * (SEC-STRIPE-01)
 * - Asynchronous decoupling with sub-500ms response SLA via dedicated executor
 * (without ForkJoinPool)
 * - Elimination of premature Inbox acknowledgment to guard against node
 * failures
 */
@Service
@ApplicationService
public class StripeWebhookProcessingService {

    private static final Logger log = LoggerFactory.getLogger(StripeWebhookProcessingService.class);

    private final FacturaApplicationService facturaService;
    private final IStripeConfigPort stripeConfig;
    private final IJurnalAudit jurnalAudit;
    private final ObjectMapper objectMapper;
    private final InboxRepo inboxRepo;
    private final Executor stripeWebhookTaskExecutor;
    private final TransactionTemplate transactionTemplate;

    public StripeWebhookProcessingService(FacturaApplicationService facturaService,
            IStripeConfigPort stripeConfig,
            IJurnalAudit jurnalAudit,
            ObjectMapper objectMapper) {
        this(facturaService, stripeConfig, jurnalAudit, objectMapper, null, null, null);
    }

    public StripeWebhookProcessingService(FacturaApplicationService facturaService,
            IStripeConfigPort stripeConfig,
            IJurnalAudit jurnalAudit,
            ObjectMapper objectMapper,
            InboxRepo inboxRepo) {
        this(facturaService, stripeConfig, jurnalAudit, objectMapper, inboxRepo, null, null);
    }

    @Autowired
    public StripeWebhookProcessingService(FacturaApplicationService facturaService,
            IStripeConfigPort stripeConfig,
            IJurnalAudit jurnalAudit,
            ObjectMapper objectMapper,
            @Autowired(required = false) InboxRepo inboxRepo,
            @Autowired(required = false) @Qualifier("stripeWebhookTaskExecutor") Executor stripeWebhookTaskExecutor,
            @Autowired(required = false) PlatformTransactionManager transactionManager) {
        this.facturaService = facturaService;
        this.stripeConfig = stripeConfig;
        this.jurnalAudit = jurnalAudit;
        this.objectMapper = objectMapper;
        this.inboxRepo = inboxRepo;
        this.stripeWebhookTaskExecutor = stripeWebhookTaskExecutor;
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
    }

    /**
     * Proceseaza webhook-ul bancar exclusiv pe baza payload-ului semnat criptografic de Stripe.
     * Orice incercare de suprascriere prin parametri externi a fost eliminata (CRIT-02).
     */
    public WebhookProcessingResultDTO proceseazaWebhookBanca(String sigHeader, String payload) {
        return processSyncWebhook(payload, sigHeader, true);
    }

    /**
     * Procesare standard sincronica a webhook-ului Stripe.
     */
    public WebhookProcessingResultDTO proceseazaStripeStandard(String rawPayload, String sigHeader) {
        log.info("[Stripe Webhook Standard] Received webhook payload of size: {} bytes",
                rawPayload != null ? rawPayload.length() : 0);
        return processSyncWebhook(rawPayload, sigHeader, false);
    }

    /**
     * Procesare asincrona decuplata cu Transactional Inbox atomic (CRIT-03 / SEC-STRIPE-01).
     * Semnatura este validata sincron; inregistrarea in Inbox si actualizarea financiara
     * ruleaza atomic in aceeasi tranzactie pe worker-ul dedicat (zero premature ack).
     */
    public WebhookProcessingResultDTO proceseazaStripeAsincron(String rawPayload, String sigHeader) {
        log.info("[Stripe Webhook Async] Received webhook for asynchronous processing: {} bytes",
                rawPayload != null ? rawPayload.length() : 0);

        VerifiedWebhookOutcome verified = verifySignatureAndConstructEvent(rawPayload, sigHeader);
        if (verified.errorResult() != null) {
            return verified.errorResult();
        }
        Event event = verified.event();
        String eventId = event.getId();
        String eventType = event.getType();
        UUID inboxEventUuid = toInboxUuid(eventId);

        if (inboxRepo != null && inboxEventUuid != null && inboxRepo.existaEveniment("stripe-webhook", inboxEventUuid)) {
            log.info("[Stripe Webhook Inbox] Duplicate event {} detected. Returning immediate 200 OK without reprocessing.",
                    eventId);
            return WebhookProcessingResultDTO.success("success", "Eveniment deja procesat (idempotent)",
                    eventId, eventType);
        }

        Runnable asyncTask = () -> {
            try {
                WebhookProcessingResultDTO outcome = executeVerifiedEventInTransaction(event, rawPayload, false);
                if (outcome.statusCode() >= 400) {
                    log.warn("[Stripe Webhook Async Worker] Failed processing event {} (status {}): {}",
                            eventId, outcome.statusCode(), outcome.message());
                    jurnalAudit.inregistreazaAcces("STRIPE_WEBHOOK_ASYNC_FAILED",
                            "Event: " + eventId + " Eroare: " + outcome.message());
                }
            } catch (Exception ex) {
                log.error("[Stripe Webhook Async Worker Error] Error during asynchronous processing: {}",
                        ex.getMessage(), ex);
                jurnalAudit.inregistreazaAcces("STRIPE_WEBHOOK_ASYNC_FAILED",
                        "Event: " + eventId + " Eroare: " + ex.getMessage());
            }
        };

        if (stripeWebhookTaskExecutor != null) {
            stripeWebhookTaskExecutor.execute(asyncTask);
        } else {
            CompletableFuture.runAsync(asyncTask);
        }

        return WebhookProcessingResultDTO.success("success", "Eveniment receptionat si transmis la procesare asincrona",
                eventId, eventType);
    }

    private WebhookProcessingResultDTO processSyncWebhook(String rawPayload, String sigHeader, boolean bankFormat) {
        VerifiedWebhookOutcome verified = verifySignatureAndConstructEvent(rawPayload, sigHeader);
        if (verified.errorResult() != null) {
            return verified.errorResult();
        }
        return executeVerifiedEventInTransaction(verified.event(), rawPayload, bankFormat);
    }

    private VerifiedWebhookOutcome verifySignatureAndConstructEvent(String rawPayload, String sigHeader) {
        if (sigHeader == null || sigHeader.isBlank()) {
            log.warn("[Stripe Security Alert] Webhook rejected: Missing mandatory 'Stripe-Signature' header.");
            jurnalAudit.inregistreazaAcces("STRIPE_WEBHOOK_REJECTED", "Missing Stripe-Signature header");
            return new VerifiedWebhookOutcome(null, WebhookProcessingResultDTO.error(400,
                    "Lipseste antetul Stripe-Signature obligatoriu pentru validarea webhook-ului", null));
        }

        if (rawPayload == null || rawPayload.isBlank()) {
            log.warn("[Stripe Security Alert] Webhook rejected: Empty payload");
            jurnalAudit.inregistreazaAcces("STRIPE_WEBHOOK_REJECTED", "Empty webhook payload");
            return new VerifiedWebhookOutcome(null, WebhookProcessingResultDTO.error(400,
                    "Lipseste corpul webhook-ului", null));
        }

        try {
            Event event = Webhook.constructEvent(rawPayload, sigHeader, stripeConfig.getWebhookSecret(), 300);
            return new VerifiedWebhookOutcome(event, null);
        } catch (SignatureVerificationException ex) {
            log.warn("[Stripe Security Alert] Invalid signature on Stripe webhook: {}", ex.getMessage());
            jurnalAudit.inregistreazaAcces("STRIPE_WEBHOOK_INVALID_SIGNATURE",
                    "Semnatura Stripe invalida: " + ex.getMessage());
            return new VerifiedWebhookOutcome(null,
                    WebhookProcessingResultDTO.error(400, "Semnatura Stripe invalida", ex.getMessage()));
        } catch (Exception ex) {
            log.error("[Stripe Webhook Error] Failed to parse webhook event: {}", ex.getMessage());
            jurnalAudit.inregistreazaAcces("STRIPE_WEBHOOK_ERROR", ex.getMessage());
            return new VerifiedWebhookOutcome(null,
                    WebhookProcessingResultDTO.error(400, "Eroare la parsarea webhook-ului", ex.getMessage()));
        }
    }

    private WebhookProcessingResultDTO executeVerifiedEventInTransaction(
            Event event, String rawPayload, boolean bankFormat) {
        try {
            if (transactionTemplate != null) {
                return transactionTemplate.execute(status -> applyVerifiedEvent(event, rawPayload, bankFormat));
            }
            return applyVerifiedEvent(event, rawPayload, bankFormat);
        } catch (NoSuchElementException | IllegalArgumentException ex) {
            log.warn("[Stripe Webhook Processing] Invalid payload/order for event {}: {}",
                    event.getId(), ex.getMessage());
            jurnalAudit.inregistreazaAcces("STRIPE_WEBHOOK_BAD_REQUEST", ex.getMessage());
            return WebhookProcessingResultDTO.error(400,
                    "Eroare la procesarea starii comenzii: " + ex.getMessage(), null);
        } catch (Exception ex) {
            log.error("[Stripe Webhook Processing Error] Unexpected failure processing event {}: {}",
                    event.getId(), ex.getMessage(), ex);
            jurnalAudit.inregistreazaAcces("STRIPE_WEBHOOK_PROCESSING_FAILED", ex.getMessage());
            return WebhookProcessingResultDTO.error(500,
                    "Eroare interna la procesarea webhook-ului Stripe", ex.getMessage());
        }
    }

    private WebhookProcessingResultDTO applyVerifiedEvent(Event event, String rawPayload, boolean bankFormat) {
        String eventId = event.getId();
        String eventType = event.getType();

        UUID inboxEventUuid = toInboxUuid(eventId);
        if (inboxRepo != null && inboxEventUuid != null) {
            boolean registered = transactionTemplate != null
                    ? inboxRepo.incearcaInregistrareInTranzactie("stripe-webhook", inboxEventUuid)
                    : inboxRepo.incearcaInregistrare("stripe-webhook", inboxEventUuid);
            if (!registered) {
                log.info("[Stripe Webhook Inbox] Event {} already processed in Inbox (idempotent no-op).", eventId);
                return WebhookProcessingResultDTO.success("success", "Eveniment deja procesat (idempotent)",
                        eventId, eventType);
            }
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(rawPayload);
        } catch (Exception ex) {
            throw new IllegalArgumentException("Payload JSON invalid pentru evenimentul Stripe " + eventId, ex);
        }
        JsonNode dataObject = root.path("data").path("object");

        if ("payment_intent.succeeded".equalsIgnoreCase(eventType)
                || "charge.succeeded".equalsIgnoreCase(eventType)) {
            UUID ordinId = extractOrdinId(event, dataObject);
            if (ordinId == null) {
                throw new IllegalArgumentException("Lipseste ordinId din metadata webhook-ului Stripe");
            }
            Long amountMinor = extractAmountMinorUnits(event, dataObject);
            String currency = extractCurrency(event, dataObject);
            facturaService.inregistreazaExecutiePlata(ordinId, amountMinor, currency);
            jurnalAudit.inregistreazaAcces("STRIPE_WEBHOOK_PROCESSED",
                    "Executie inregistrata pentru ordinul: " + ordinId);
            return WebhookProcessingResultDTO.success(
                    bankFormat ? "Executat" : "success",
                    bankFormat ? "Plata inregistrata cu succes" : "Executie inregistrata",
                    eventId,
                    eventType);
        }

        if ("payment_intent.payment_failed".equalsIgnoreCase(eventType)) {
            UUID ordinId = extractOrdinId(event, dataObject);
            if (ordinId == null) {
                throw new IllegalArgumentException("Lipseste ordinId din metadata webhook-ului Stripe");
            }
            String failureReason = extractFailureReason(dataObject, eventType);
            facturaService.respingeDeBanca(new RespingereBancaCommand(ordinId, failureReason));
            jurnalAudit.inregistreazaAcces("STRIPE_WEBHOOK_REJECTED",
                    "Respingere inregistrata pentru ordinul: " + ordinId);
            return WebhookProcessingResultDTO.success(
                    bankFormat ? "RespinsDeBanca" : "success",
                    failureReason,
                    eventId,
                    eventType);
        }

        jurnalAudit.inregistreazaAcces("STRIPE_WEBHOOK_IGNORED", "Tip eveniment netratat: " + eventType);
        return WebhookProcessingResultDTO.success(
                bankFormat ? "Ignored" : "ignored",
                bankFormat ? "Eveniment receptionat dar netratat" : "Eveniment ignorat",
                eventId,
                eventType);
    }

    private UUID extractOrdinId(Event event, JsonNode dataObject) {
        if (event.getDataObjectDeserializer().getObject().isPresent()) {
            StripeObject stripeObj = event.getDataObjectDeserializer().getObject().get();
            if (stripeObj instanceof PaymentIntent intent && intent.getMetadata() != null
                    && intent.getMetadata().containsKey("idOrdin")) {
                return UUID.fromString(intent.getMetadata().get("idOrdin"));
            }
            if (stripeObj instanceof Charge charge && charge.getMetadata() != null
                    && charge.getMetadata().containsKey("idOrdin")) {
                return UUID.fromString(charge.getMetadata().get("idOrdin"));
            }
        }
        JsonNode metadata = dataObject.path("metadata");
        if (metadata.has("idOrdin") && !metadata.get("idOrdin").asText("").isBlank()) {
            return UUID.fromString(metadata.get("idOrdin").asText().trim());
        }
        if (dataObject.has("description") && dataObject.get("description").asText("").contains("Ordin ")) {
            String desc = dataObject.get("description").asText();
            return UUID.fromString(desc.substring(desc.indexOf("Ordin ") + 6).trim());
        }
        return null;
    }

    private Long extractAmountMinorUnits(Event event, JsonNode dataObject) {
        if (event.getDataObjectDeserializer().getObject().isPresent()) {
            StripeObject stripeObj = event.getDataObjectDeserializer().getObject().get();
            if (stripeObj instanceof PaymentIntent intent) {
                if (intent.getAmountReceived() != null && intent.getAmountReceived() > 0) {
                    return intent.getAmountReceived();
                }
                if (intent.getAmount() != null) {
                    return intent.getAmount();
                }
            }
            if (stripeObj instanceof Charge charge && charge.getAmount() != null) {
                return charge.getAmount();
            }
        }
        if (dataObject.hasNonNull("amount_received") && dataObject.get("amount_received").asLong(0) > 0) {
            return dataObject.get("amount_received").asLong();
        }
        if (dataObject.hasNonNull("amount") && dataObject.get("amount").isNumber()) {
            return dataObject.get("amount").asLong();
        }
        return null;
    }

    private String extractCurrency(Event event, JsonNode dataObject) {
        if (event.getDataObjectDeserializer().getObject().isPresent()) {
            StripeObject stripeObj = event.getDataObjectDeserializer().getObject().get();
            if (stripeObj instanceof PaymentIntent intent && intent.getCurrency() != null) {
                return intent.getCurrency();
            }
            if (stripeObj instanceof Charge charge && charge.getCurrency() != null) {
                return charge.getCurrency();
            }
        }
        if (dataObject.hasNonNull("currency")) {
            return dataObject.get("currency").asText();
        }
        return null;
    }

    private String extractFailureReason(JsonNode dataObject, String eventType) {
        JsonNode errorMsg = dataObject.path("last_payment_error").path("message");
        if (!errorMsg.isMissingNode() && !errorMsg.asText("").isBlank()) {
            return errorMsg.asText();
        }
        return "Plata respinsa prin webhook Stripe (" + eventType + ")";
    }

    private UUID toInboxUuid(String eventId) {
        if (eventId == null || eventId.isBlank()) {
            return null;
        }
        return UUID.nameUUIDFromBytes(("stripe:" + eventId).getBytes(StandardCharsets.UTF_8));
    }

    private record VerifiedWebhookOutcome(Event event, WebhookProcessingResultDTO errorResult) {
    }
}
