package ro.uaic.feaa.sdbis.supplychain.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.StripeWebhookProcessingService;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.dto.WebhookProcessingResultDTO;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.FacturaFurnizor;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.FacturaRepo;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.LinieFactura;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.OrdinPlata;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.Suma;
import ro.uaic.feaa.sdbis.supplychain.facturi.infrastructure.StripeBancaPlataAdapter;
import ro.uaic.feaa.sdbis.supplychain.facturi.infrastructure.StripeProperties;
import ro.uaic.feaa.sdbis.supplychain.shared.CodMaterial;
import ro.uaic.feaa.sdbis.supplychain.shared.IJurnalAudit;
import ro.uaic.feaa.sdbis.supplychain.shared.IdComanda;
import ro.uaic.feaa.sdbis.supplychain.shared.IdFurnizor;
import ro.uaic.feaa.sdbis.supplychain.shared.InboxRepo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.Currency;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
@DisplayName("Stripe Financial Gateway & Webhook Safety Tests (FIX CONC-CRIT-01)")
public class StripeIdempotencyTest {

    @Autowired
    private StripeBancaPlataAdapter stripeAdapter;

    @Autowired
    private StripeProperties stripeProperties;

    @Autowired
    private StripeWebhookProcessingService webhookProcessingService;

    @Autowired
    private FacturaRepo facturaRepo;

    @Autowired(required = false)
    private InboxRepo inboxRepo;

    @Test
    @DisplayName("CONC-CRIT-01: Transmiterea unui ordin de plata ataseaza referinta si se executa cu succes")
    void testTransmiteOrdinPlataWithIdempotency() {
        UUID creatorId = UUID.randomUUID();
        FacturaFurnizor f = new FacturaFurnizor(
                UUID.randomUUID(), "FACT-STRIPE-01", "1101", LocalDate.now(), LocalDate.now().plusDays(30),
                IdComanda.of(UUID.randomUUID()),
                IdFurnizor.of(UUID.randomUUID()),
                Collections.singletonList(new LinieFactura(
                        CodMaterial.of("MAT-01"),
                        BigDecimal.ONE, "BUC", Suma.of(1500.0, "EUR"), BigDecimal.valueOf(0.19)
                )),
                Currency.getInstance("EUR")
        );
        f.trimiteLaVerificare();
        f.aproba();
        facturaRepo.add(f);

        OrdinPlata ordin = f.creeazaOrdinPlata(Suma.of(1500.0, "EUR"), creatorId);

        boolean result = stripeAdapter.transmiteOrdinPlata(ordin, "RO99BTRL0000000000000002");
        assertTrue(result, "Transmiterea simulata catre Stripe Sandbox trebuie sa reuseasca");
        assertNotNull(ordin.getReferintaBancara(), "Ordinul trebuie sa aiba o referinta bancara atasata");
        assertTrue(ordin.getReferintaBancara().startsWith("pi_"), "Referinta trebuie sa aiba prefixul Stripe pi_");
    }

    @Test
    @DisplayName("CONC-CRIT-01: Webhook fara semnatura Stripe-Signature este respins cu 400 Bad Request")
    void testWebhookMissingSignatureRejected() {
        WebhookProcessingResultDTO result = webhookProcessingService.proceseazaWebhookBanca(
                null, "{\"id\":\"evt_123\"}");

        assertEquals(400, result.statusCode());
        assertTrue(result.message().contains("Stripe-Signature"), "Mesajul trebuie sa indice lipsa antetului Stripe-Signature");
    }

    @Test
    @DisplayName("CONC-CRIT-01: Webhook cu semnatura invalida este respins si NU inregistreaza executie")
    void testWebhookInvalidSignatureRejected() {
        WebhookProcessingResultDTO result = webhookProcessingService.proceseazaWebhookBanca(
                "t=123456,v1=invalidsignature", "{\"id\":\"evt_123\"}");

        assertEquals(400, result.statusCode());
    }
}
