package ro.uaic.feaa.sdbis.supplychain.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stripe.Stripe;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import ro.uaic.feaa.sdbis.supplychain.calitate.application.CalitateApplicationService;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.Furnizor;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.FurnizorRepo;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.Iban;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.StareFurnizor;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.ComandaApplicationService;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.command.CreeazaComandaCommand;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.Cantitate;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.ComandaAprovizionare;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.LinieComanda;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.PretConformitateCalculator;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.PretUnitar;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.StareComanda;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.FacturaApplicationService;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.CreeazaOrdinPlataCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.TransmiteOrdinCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.FacturaFurnizor;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.FacturaRepo;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.LinieFactura;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.OrdinPlata;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.OrdinPlataRepo;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.StareOrdinPlata;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.Suma;
import ro.uaic.feaa.sdbis.supplychain.facturi.infrastructure.StripeBancaPlataAdapter;
import ro.uaic.feaa.sdbis.supplychain.facturi.infrastructure.StripeProperties;
import ro.uaic.feaa.sdbis.supplychain.infrastructure.messaging.RabbitMqEventConsumerService;
import ro.uaic.feaa.sdbis.supplychain.notificari.JpaNotificationChannel;
import ro.uaic.feaa.sdbis.supplychain.notificari.NotificareStocataEntity;
import ro.uaic.feaa.sdbis.supplychain.notificari.NotificareStocataRepository;
import ro.uaic.feaa.sdbis.supplychain.notificari.NotificariDispatcherService;
import ro.uaic.feaa.sdbis.supplychain.securitate.JwtTokenService;
import ro.uaic.feaa.sdbis.supplychain.securitate.RbacSecurityFilter;
import ro.uaic.feaa.sdbis.supplychain.shared.CodMaterial;
import ro.uaic.feaa.sdbis.supplychain.shared.DeadLetterMessageEntity;
import ro.uaic.feaa.sdbis.supplychain.shared.DocumentStorageService;
import ro.uaic.feaa.sdbis.supplychain.shared.IDeadLetterParkingLotRepo;
import ro.uaic.feaa.sdbis.supplychain.shared.IdComanda;
import ro.uaic.feaa.sdbis.supplychain.shared.IdFurnizor;
import ro.uaic.feaa.sdbis.supplychain.shared.InboxRepo;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.Currency;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("Audit Security & Reliability Remediation Verification (CRIT-01..06, HIGH-01..07, MED-05, LOW-03)")
public class SecurityAndReliabilityAuditVerificationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private RbacSecurityFilter rbacSecurityFilter;

    @Autowired
    private StripeProperties stripeProperties;

    @Autowired
    private FacturaRepo facturaRepo;

    @Autowired
    private OrdinPlataRepo ordinRepo;

    @Autowired
    private FacturaApplicationService facturaAppService;

    @Autowired
    private ComandaApplicationService comandaAppService;

    @Autowired
    private CalitateApplicationService calitateAppService;

    @Autowired
    private FurnizorRepo furnizorRepo;

    @Autowired
    private InboxRepo inboxRepo;

    @Autowired
    private RabbitMqEventConsumerService rabbitConsumerService;

    @Autowired
    private IDeadLetterParkingLotRepo deadLetterRepo;

    @Autowired
    private DocumentStorageService documentStorageService;

    @Autowired
    private StripeBancaPlataAdapter stripeAdapter;

    @Autowired
    private JpaNotificationChannel jpaNotificationChannel;

    @Autowired
    private NotificareStocataRepository notificareRepo;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    @DisplayName("CRIT-01: /api/v1/** RBAC enforcement & restricted /actuator/** exposure")
    void testCrit01RbacV1AndActuatorHardening() throws Exception {
        rbacSecurityFilter.setMockHeadersEnabled(true);
        rbacSecurityFilter.setAllowAnonymousFallback(false);

        // 1. ROLE_PROCUREMENT blocked from /api/v1/facturi (403 Forbidden)
        mockMvc.perform(get("/api/v1/facturi")
                        .header("X-User-Role", "ROLE_PROCUREMENT")
                        .header("X-User-Id", UUID.randomUUID().toString()))
                .andExpect(status().isForbidden());

        // 2. /actuator/health and /actuator/info public; /actuator/metrics & /actuator/env blocked for anonymous & non-admin
        int infoStatus = mockMvc.perform(get("/actuator/info")).andReturn().getResponse().getStatus();
        assertTrue(infoStatus != 401 && infoStatus != 403,
                "/actuator/info must bypass auth filter (got status " + infoStatus + ")");
        int healthStatus = mockMvc.perform(get("/actuator/health")).andReturn().getResponse().getStatus();
        assertTrue(healthStatus == 200 || healthStatus == 503,
                "/actuator/health must bypass auth (got status " + healthStatus + ")");
        mockMvc.perform(get("/actuator/metrics"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/env"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/metrics")
                        .header("X-User-Role", "ROLE_PROCUREMENT")
                        .header("X-User-Id", UUID.randomUUID().toString()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/facturi")
                        .header("X-User-Role", "ROLE_FINANCE")
                        .header("X-User-Id", UUID.randomUUID().toString()))
                .andExpect(status().isOk());
        int adminMetricsStatus = mockMvc.perform(get("/actuator/metrics")
                        .header("X-User-Role", "ROLE_ADMIN")
                        .header("X-User-Id", UUID.randomUUID().toString()))
                .andReturn().getResponse().getStatus();
        assertTrue(adminMetricsStatus != 401 && adminMetricsStatus != 403,
                "ROLE_ADMIN must pass RBAC on /actuator/metrics (got status " + adminMetricsStatus + ")");

        // 3. Public v1 Stripe webhook reaches controller without JWT (fails signature check with 400, not 401)
        mockMvc.perform(post("/api/v1/facturi/ordine-plata/webhook-banca")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("CRIT-02 & CRIT-03: Tampered Stripe query params ignored, amount mismatch rolls back atomic inbox, valid webhook succeeds idempotently")
    void testCrit02AndCrit03StripeWebhookTamperingAndAtomicInbox() throws Exception {
        UUID facturaId = createApprovedInvoiceInDb(new BigDecimal("1000.00"), "EUR"); // 1190.00 EUR incl 19% VAT
        UUID creatorId = UUID.randomUUID();
        UUID approverId = UUID.randomUUID();
        UUID ordinId = facturaAppService.creeazaOrdinPlata(
                new CreeazaOrdinPlataCommand(facturaId, Suma.of(new BigDecimal("1190.00"), "EUR"), creatorId));
        facturaAppService.aprobaOrdin(ordinId, approverId);
        facturaAppService.transmiteOrdin(new TransmiteOrdinCommand(ordinId, "RO49AAAA1B31007593840000"));

        // Mismatched amount (100 cents instead of 119000 cents) -> must reject 400 AND NOT commit inbox row!
        String badEventId = "evt_" + UUID.randomUUID().toString().replace("-", "");
        UUID badInboxUuid = UUID.nameUUIDFromBytes(("stripe:" + badEventId).getBytes(StandardCharsets.UTF_8));
        String badPayload = """
                {
                  "id": "%s",
                  "object": "event",
                  "api_version": "2024-06-20",
                  "type": "payment_intent.succeeded",
                  "data": {
                    "object": {
                      "id": "pi_test_bad_amount",
                      "object": "payment_intent",
                      "amount": 100,
                      "amount_received": 100,
                      "currency": "eur",
                      "metadata": { "idOrdin": "%s" }
                    }
                  }
                }
                """.formatted(badEventId, ordinId);
        String badSig = computeStripeSignature(stripeProperties.getWebhookSecret(), badPayload);

        // Even with spoofed query param & status=FAILED, controller ignores query params and verifies signed payload
        mockMvc.perform(post("/api/v1/facturi/ordine-plata/webhook-banca")
                        .param("ordinId", UUID.randomUUID().toString())
                        .param("status", "FAILED")
                        .header("Stripe-Signature", badSig)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(badPayload))
                .andExpect(status().isBadRequest());

        assertFalse(inboxRepo.existaEveniment("stripe-webhook", badInboxUuid),
                "CRIT-03: Inbox row must rollback atomically when payment execution fails");
        assertEquals(StareOrdinPlata.TransmisLaBanca, ordinRepo.findById(ordinId).orElseThrow().getStareOrdin());

        // Now send valid signed webhook with exact minor units (119000 EUR cents)
        String okEventId = "evt_" + UUID.randomUUID().toString().replace("-", "");
        UUID okInboxUuid = UUID.nameUUIDFromBytes(("stripe:" + okEventId).getBytes(StandardCharsets.UTF_8));
        String okPayload = """
                {
                  "id": "%s",
                  "object": "event",
                  "api_version": "2024-06-20",
                  "type": "payment_intent.succeeded",
                  "data": {
                    "object": {
                      "id": "pi_test_ok_amount",
                      "object": "payment_intent",
                      "amount": 119000,
                      "amount_received": 119000,
                      "currency": "eur",
                      "metadata": { "idOrdin": "%s" }
                    }
                  }
                }
                """.formatted(okEventId, ordinId);
        String okSig = computeStripeSignature(stripeProperties.getWebhookSecret(), okPayload);

        mockMvc.perform(post("/api/v1/facturi/ordine-plata/webhook-banca")
                        .header("Stripe-Signature", okSig)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(okPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventId").value(okEventId));

        assertTrue(inboxRepo.existaEveniment("stripe-webhook", okInboxUuid));
        assertEquals(StareOrdinPlata.Executat, ordinRepo.findById(ordinId).orElseThrow().getStareOrdin());

        // Duplicate delivery -> 200 OK idempotent
        mockMvc.perform(post("/api/v1/facturi/ordine-plata/webhook-banca")
                        .header("Stripe-Signature", okSig)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(okPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value(containsString("deja procesat")));
    }

    @Test
    @DisplayName("CRIT-04: Prod profile fails fast when JWT_SECRET or Stripe keys are missing/weak")
    void testCrit04ProdFailFastConfigValidation() {
        MockEnvironment prodEnv = new MockEnvironment().withProperty("spring.profiles.active", "prod");
        prodEnv.setActiveProfiles("prod");

        assertThrows(IllegalStateException.class, () -> new JwtTokenService("", objectMapper, prodEnv));
        assertThrows(IllegalStateException.class, () -> new JwtTokenService("short-secret", objectMapper, prodEnv));

        StripeProperties badStripe = new StripeProperties();
        badStripe.setApiKey("sk_test_mock_key");
        badStripe.setWebhookSecret("");
        ReflectionTestUtils.setField(badStripe, "environment", prodEnv);
        assertThrows(IllegalStateException.class, badStripe::validateConfiguration);
    }

    @Test
    @DisplayName("CRIT-05: persists referintaBancara and prevents concurrent double payment via PESSIMISTIC_WRITE + pending order sum")
    void testCrit05DoublePaymentLockAndBankReferencePersistence() throws Exception {
        UUID facturaId = createApprovedInvoiceInDb(new BigDecimal("1000.00"), "EUR"); // 1190.00 EUR gross
        UUID creator1 = UUID.randomUUID();
        UUID creator2 = UUID.randomUUID();

        // Concurrent 700 EUR + 700 EUR = 1400 EUR > 1190 EUR total invoice -> strictly 1 succeeds, 1 fails
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Boolean> task1 = () -> {
                try {
                    facturaAppService.creeazaOrdinPlata(
                            new CreeazaOrdinPlataCommand(facturaId, Suma.of(new BigDecimal("700.00"), "EUR"), creator1));
                    return true;
                } catch (IllegalStateException ex) {
                    return false;
                }
            };
            Callable<Boolean> task2 = () -> {
                try {
                    facturaAppService.creeazaOrdinPlata(
                            new CreeazaOrdinPlataCommand(facturaId, Suma.of(new BigDecimal("700.00"), "EUR"), creator2));
                    return true;
                } catch (IllegalStateException ex) {
                    return false;
                }
            };
            List<Future<Boolean>> futures = pool.invokeAll(List.of(task1, task2));
            long succeeded = futures.stream().filter(f -> {
                try { return f.get(); } catch (Exception e) { return false; }
            }).count();
            assertEquals(1, succeeded, "Exactly one payment order can fit in the remaining invoice balance");
        } finally {
            pool.shutdownNow();
        }

        OrdinPlata ordin = ordinRepo.findOrdinePlata(facturaId, null, 0, 10).get(0);
        facturaAppService.aprobaOrdin(ordin.getIdOrdin(), UUID.randomUUID());
        facturaAppService.transmiteOrdin(new TransmiteOrdinCommand(ordin.getIdOrdin(), "RO49AAAA1B31007593840000"));

        OrdinPlata persisted = ordinRepo.findById(ordin.getIdOrdin()).orElseThrow();
        assertNotNull(persisted.getReferintaBancara(), "referintaBancara must be persisted after bank transmission");
        assertTrue(persisted.getReferintaBancara().startsWith("pi_"));
    }

    @Test
    @DisplayName("CRIT-06: Raw malformed DLQ message persists safely without swallowing failure")
    void testCrit06RawDlqPersistence() {
        MessageProperties props = new MessageProperties();
        props.setReceivedRoutingKey("dlq.comenzi.poison");
        props.setHeader("x-exception-message", "Corrupt JSON payload");
        Message malformed = new Message("{bad-json-payload".getBytes(StandardCharsets.UTF_8), props);

        rabbitConsumerService.consumeDeadLetterEvent(malformed, "dlq.comenzi.poison");

        List<DeadLetterMessageEntity> dlqEntries = deadLetterRepo.findAll();
        assertTrue(dlqEntries.stream().anyMatch(e ->
                "dlq.comenzi.poison".equals(e.getRoutingKey())
                        && "{bad-json-payload".equals(e.getPayload())
                        && e.getErrorMessage().contains("Corrupt JSON payload")));
    }

    @Test
    @DisplayName("HIGH-01 & HIGH-04: Bulk payment uses real supplier IBAN, supplier approval uses APROBA, price compliance calculates real rate")
    void testHigh01AndHigh04RealIbanApprovalAndPriceCompliance() throws Exception {
        // 1. Create active supplier with real IBAN via Qualify ("APROBA" via CalitateV1Ctrl)
        String cui = "RO" + Math.abs(UUID.randomUUID().hashCode() % 100000000);
        Furnizor furnizor = new Furnizor(
                IdFurnizor.random(), cui, "Furnizor Audit SRL",
                null, Collections.emptySet(), new Iban("RO49AAAA1B31007593840000"),
                Collections.singleton("OTEL"), null);
        furnizor.trimiteLaEvaluare();
        transactionTemplate.executeWithoutResult(s -> furnizorRepo.add(furnizor));

        // HIGH-04: CalitateV1Ctrl /aprobari calls "APROBA"
        mockMvc.perform(post("/api/v1/calitate/furnizori/" + furnizor.getIdFurnizor().getValue() + "/aprobari")
                        .header("X-User-Role", "ROLE_QUALITY")
                        .header("X-User-Id", UUID.randomUUID().toString()))
                .andExpect(status().isOk());
        assertEquals(StareFurnizor.Aprobat, furnizorRepo.findById(furnizor.getIdFurnizor()).orElseThrow().getStareFurnizor());

        // HIGH-01: Create invoice & approved order for this supplier -> bulk-transmitere succeeds with supplier's real IBAN
        UUID facturaId = createApprovedInvoiceForSupplierInDb(furnizor.getIdFurnizor(), new BigDecimal("500.00"), "EUR");
        UUID ordinId = facturaAppService.creeazaOrdinPlata(
                new CreeazaOrdinPlataCommand(facturaId, Suma.of(new BigDecimal("595.00"), "EUR"), UUID.randomUUID()));
        facturaAppService.aprobaOrdin(ordinId, UUID.randomUUID());

        // Partial bulk: 1 valid order + 1 nonexistent order -> LOW-03 returns 207 Multi-Status!
        mockMvc.perform(post("/api/v1/facturi/ordine-plata/bulk-transmitere")
                        .header("X-User-Role", "ROLE_ADMIN")
                        .header("X-User-Id", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "ordineIds": ["%s", "%s"] }
                                """.formatted(ordinId, UUID.randomUUID())))
                .andExpect(status().isMultiStatus())
                .andExpect(jsonPath("$.reusite").value(1))
                .andExpect(jsonPath("$.esuate").value(1));

        // HIGH-04: PretConformitateCalculator real baseline comparison (5% tolerance)
        ComandaAprovizionare baselineOrder = new ComandaAprovizionare(
                IdComanda.random(), "CMD-BASE-" + UUID.randomUUID(), furnizor.getIdFurnizor(), UUID.randomUUID(),
                LocalDate.now().minusDays(20), LocalDate.now(), "Depozit",
                List.of(new LinieComanda(CodMaterial.of("MAT-OTEL"), Cantitate.of(10.0, "KG"), PretUnitar.of(new BigDecimal("100.00"), "EUR"))));
        ComandaAprovizionare inflatedOrder = new ComandaAprovizionare(
                IdComanda.random(), "CMD-HIGH-" + UUID.randomUUID(), furnizor.getIdFurnizor(), UUID.randomUUID(),
                LocalDate.now(), LocalDate.now().plusDays(5), "Depozit",
                List.of(new LinieComanda(CodMaterial.of("MAT-OTEL"), Cantitate.of(10.0, "KG"), PretUnitar.of(new BigDecimal("120.00"), "EUR"))));
        BigDecimal compliance = PretConformitateCalculator.calculeazaConformitatePret(
                List.of(baselineOrder, inflatedOrder),
                List.of(baselineOrder, inflatedOrder));
        assertEquals(0, new BigDecimal("50.00").compareTo(compliance));
    }

    @Test
    @DisplayName("HIGH-02 & HIGH-05 & MED-05: Missing auth rejected, DMS IDOR & magic-byte validation, CSV formula escaping")
    void testHigh02High05Med05AuthIdorMagicBytesAndCsv() throws Exception {
        // HIGH-02: No authentication in SecurityContextHolder -> AccessDeniedException (not random UUID)
        UUID ownerId = UUID.randomUUID();
        UUID attackerId = UUID.randomUUID();
        IdFurnizor approvedSupplier = createApprovedSupplierInDb();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(ownerId.toString(), null,
                        List.of(new SimpleGrantedAuthority("ROLE_PROCUREMENT"))));
        IdComanda realOrderId;
        try {
            realOrderId = comandaAppService.creeazaComanda(new CreeazaComandaCommand(
                    "=CMD|'/C calc'!A0", approvedSupplier, ownerId,
                    LocalDate.now(), LocalDate.now().plusDays(5), "Depozit",
                    List.of(
                            new LinieComanda(CodMaterial.of("MAT-CSV-1"), Cantitate.of(1.0, "BUC"), PretUnitar.of(new BigDecimal("10.00"), "EUR")),
                            new LinieComanda(CodMaterial.of("MAT-CSV-2"), Cantitate.of(2.0, "BUC"), PretUnitar.of(new BigDecimal("15.00"), "EUR")))));
        } finally {
            SecurityContextHolder.clearContext();
        }
        assertThrows(AccessDeniedException.class, () -> comandaAppService.valideazaSiAproba(realOrderId));

        // HIGH-05: DMS IDOR protection
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(ownerId.toString(), null,
                        List.of(new SimpleGrantedAuthority("ROLE_PROCUREMENT"))));
        var doc = documentStorageService.salveazaDocumentValidat(
                "COMANDA_SEMNATA", UUID.randomUUID(), "contract.pdf", "application/pdf",
                "%PDF-1.4 Test Content".getBytes(StandardCharsets.UTF_8));
        SecurityContextHolder.clearContext();

        // Attacker ROLE_PROCUREMENT tries to download owner's document -> 403 Forbidden
        mockMvc.perform(get("/api/v1/documente/" + doc.getId())
                        .header("X-User-Role", "ROLE_PROCUREMENT")
                        .header("X-User-Id", attackerId.toString()))
                .andExpect(status().isForbidden());

        // MED-05: Fake .pdf with HTML bytes rejected with 400 Bad Request
        MockMultipartFile disguisedHtml = new MockMultipartFile(
                "fisier", "evil.pdf", "application/pdf", "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/v1/documente")
                        .file(disguisedHtml)
                        .param("tipDocument", "COMANDA_SEMNATA")
                        .param("referintaId", UUID.randomUUID().toString())
                        .header("X-User-Role", "ROLE_PROCUREMENT")
                        .header("X-User-Id", ownerId.toString()))
                .andExpect(status().isBadRequest());

        // MED-05: CSV formula injection neutralized & HIGH-05: stergeLinieComanda IDOR check
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(attackerId.toString(), null,
                        List.of(new SimpleGrantedAuthority("ROLE_PROCUREMENT"))));
        try {
            assertThrows(AccessDeniedException.class,
                    () -> comandaAppService.stergeLinieComanda(realOrderId, "MAT-CSV-2"));
        } finally {
            SecurityContextHolder.clearContext();
        }
        mockMvc.perform(get("/api/v1/comenzi/export")
                        .accept("text/csv", "*/*")
                        .header("X-User-Role", "ROLE_ADMIN")
                        .header("X-User-Id", UUID.randomUUID().toString()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("\"'=CMD|'/C calc'!A0\"")));
    }

    @Test
    @DisplayName("HIGH-06 & HIGH-07: Stripe.apiKey not globally mutated & JpaNotificationChannel persists notifications")
    void testHigh06AndHigh07StripeIsolationAndPersistentNotifications() {
        Stripe.apiKey = null;
        FacturaFurnizor f = new FacturaFurnizor(
                UUID.randomUUID(), "F-ISO", "9001", LocalDate.now(), LocalDate.now().plusDays(15),
                IdComanda.random(), IdFurnizor.random(),
                List.of(new LinieFactura(CodMaterial.of("MAT-JPY"), BigDecimal.ONE, "BUC",
                        Suma.of(new BigDecimal("500"), "JPY"), BigDecimal.ZERO)),
                Currency.getInstance("JPY"));
        f.trimiteLaVerificare();
        f.aproba();
        OrdinPlata ordinJpy = f.creeazaOrdinPlata(Suma.of(new BigDecimal("500"), "JPY"), UUID.randomUUID());

        assertTrue(stripeAdapter.transmiteOrdinPlata(ordinJpy, "JP00BANK000000000001"));
        assertNull(Stripe.apiKey, "HIGH-06: Global static Stripe.apiKey must remain untouched");

        UUID refId = UUID.randomUUID();
        UUID notifId = UUID.randomUUID();
        jpaNotificationChannel.send(new NotificariDispatcherService.NotificareRecord(
                notifId, Instant.now(), "SCADENTA_APROPIATA", refId, "Factura scadenta in 3 zile", "WARNING"));

        List<NotificareStocataEntity> stored = notificareRepo.findByEntitateIdOrderByCreatedAtDesc(refId);
        assertEquals(1, stored.size());
        assertEquals(notifId, stored.get(0).getId());
    }

    private IdFurnizor createApprovedSupplierInDb() {
        String cui = "RO" + Math.abs(UUID.randomUUID().hashCode() % 100000000);
        Furnizor furnizor = new Furnizor(
                IdFurnizor.random(), cui, "Furnizor Verificare " + cui,
                null, Collections.emptySet(), new Iban("RO49AAAA1B31007593840000"),
                Collections.singleton("OTEL"), null);
        furnizor.trimiteLaEvaluare();
        furnizor.aproba();
        transactionTemplate.executeWithoutResult(s -> furnizorRepo.add(furnizor));
        return furnizor.getIdFurnizor();
    }

    private UUID createApprovedInvoiceInDb(BigDecimal netAmount, String currencyCode) {
        return createApprovedInvoiceForSupplierInDb(IdFurnizor.random(), netAmount, currencyCode);
    }

    private UUID createApprovedInvoiceForSupplierInDb(IdFurnizor furnizorId, BigDecimal netAmount, String currencyCode) {
        UUID facturaId = UUID.randomUUID();
        FacturaFurnizor f = new FacturaFurnizor(
                facturaId, "FAUD", String.valueOf(Math.abs(facturaId.hashCode() % 100000)),
                LocalDate.now(), LocalDate.now().plusDays(15),
                IdComanda.random(), furnizorId,
                List.of(new LinieFactura(CodMaterial.of("MAT-AUDIT"), BigDecimal.ONE, "BUC",
                        Suma.of(netAmount, currencyCode), new BigDecimal("0.19"))),
                Currency.getInstance(currencyCode));
        f.trimiteLaVerificare();
        f.aproba();
        transactionTemplate.executeWithoutResult(s -> facturaRepo.add(f));
        return facturaId;
    }

    private String computeStripeSignature(String secret, String payload) throws Exception {
        long timestamp = Instant.now().getEpochSecond();
        String signedPayload = timestamp + "." + payload;
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] digest = mac.doFinal(signedPayload.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder();
        for (byte b : digest) {
            hex.append(String.format("%02x", b));
        }
        return "t=" + timestamp + ",v1=" + hex;
    }
}
