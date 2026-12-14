package ro.uaic.feaa.sdbis.supplychain.shared.fx;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.ComandaSummaryVO;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.FacturaFurnizor;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.LinieFactura;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.LinieNIR;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.LinieSumar;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.NIR;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.OrdinPlata;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.ReconciliereService;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.RezultatReconciliere;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.Suma;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.Toleranta;
import ro.uaic.feaa.sdbis.supplychain.shared.CodMaterial;
import ro.uaic.feaa.sdbis.supplychain.shared.IdComanda;
import ro.uaic.feaa.sdbis.supplychain.shared.IdFurnizor;
import ro.uaic.feaa.sdbis.supplychain.shared.IdLot;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Currency;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExchangeRateAndCurrencyDomainTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private ExchangeRateService offlineDeterministicFx() {
        return new ExchangeRateService(
                objectMapper,
                null,
                false,
                new BigDecimal("4.9765"),
                new BigDecimal("4.5850"),
                new BigDecimal("5.8250"),
                new BigDecimal("5.2800")
        );
    }

    @Test
    @DisplayName("BNR XML parser extracts official rates, date, and multiplier=100 normalization safely")
    void parsesOfficialBnrXmlWithMultiplier() {
        String sampleBnrXml = """
                <?xml version="1.0" encoding="utf-8"?>
                <DataSet xmlns="http://www.bnr.ro/xsd">
                  <Body>
                    <OrigCurrency>RON</OrigCurrency>
                    <Cube date="2026-12-14">
                      <Rate currency="EUR">4.9770</Rate>
                      <Rate currency="USD">4.6120</Rate>
                      <Rate currency="GBP">5.9100</Rate>
                      <Rate currency="HUF" multiplier="100">1.2250</Rate>
                    </Cube>
                  </Body>
                </DataSet>
                """;

        ExchangeRateService fx = offlineDeterministicFx();
        Optional<ExchangeRateService.CachedRates> parsed = fx.parseBnrXml(sampleBnrXml);
        assertTrue(parsed.isPresent());
        assertTrue(parsed.get().live());
        assertFalse(parsed.get().stale());
        assertEquals("BNR Official (Live)", parsed.get().source());
        assertEquals(LocalDate.of(2026, 12, 14), parsed.get().asOfDate());
        assertEquals(new BigDecimal("4.977000"), parsed.get().unitsPerRon().get("EUR"));
        assertEquals(new BigDecimal("0.012250"), parsed.get().unitsPerRon().get("HUF"));
    }

    @Test
    @DisplayName("ECB/Frankfurter JSON parser computes normalized RON rates on BNR failover")
    void parsesFrankfurterJsonFailover() {
        String sampleJson = """
                {"amount":1.0,"base":"EUR","date":"2026-12-14","rates":{"RON":4.9800,"USD":1.0800,"GBP":0.8500,"CHF":0.9400}}
                """;
        ExchangeRateService fx = offlineDeterministicFx();
        Optional<ExchangeRateService.CachedRates> parsed = fx.parseFrankfurterJson(sampleJson);
        assertTrue(parsed.isPresent());
        assertTrue(parsed.get().live());
        assertEquals("ECB / Frankfurter (Live)", parsed.get().source());
        assertEquals(new BigDecimal("4.980000"), parsed.get().unitsPerRon().get("EUR"));
        // 1 USD = 4.98 / 1.08 = 4.611111 RON
        assertEquals(new BigDecimal("4.611111"), parsed.get().unitsPerRon().get("USD"));
    }

    @Test
    @DisplayName("Invalid ISO-4217 currency code throws instead of silently falling back to RON")
    void rejectsInvalidCurrencyCode() {
        ExchangeRateService fx = offlineDeterministicFx();
        assertThrows(IllegalArgumentException.class, () -> fx.normalize("INVALID"));
        assertThrows(IllegalArgumentException.class, () -> fx.normalize("ZZZ"));
        assertEquals("RON", fx.normalize(null));
        assertEquals("GBP", fx.normalize(" gbp "));
    }

    @Test
    @DisplayName("3-Way Match rejects 100 EUR PO vs 100 RON Invoice and approves FX-equivalent 497.65 RON Invoice")
    void threeWayMatchIsCurrencyAware() {
        ExchangeRateService fx = offlineDeterministicFx();
        ReconciliereService reconciliere = new ReconciliereService();

        IdComanda comandaId = IdComanda.of(UUID.randomUUID());
        IdFurnizor furnizorId = IdFurnizor.of(UUID.randomUUID());
        CodMaterial sku = CodMaterial.of("MAT-FX-001");

        ComandaSummaryVO comanda = new ComandaSummaryVO(
                comandaId,
                List.of(new LinieSumar(sku, BigDecimal.TEN, new BigDecimal("100.00"), "EUR"))
        );

        NIR nir = new NIR(
                UUID.randomUUID(),
                "NIR-FX-01",
                comandaId,
                UUID.randomUUID(),
                LocalDate.now(),
                List.of(new LinieNIR(IdLot.of(UUID.randomUUID()), sku, BigDecimal.TEN, "PCS"))
        );

        // Case 1: 100 RON invoice against 100 EUR PO -> MUST FAIL!
        FacturaFurnizor facturaSameNumberWrongCurrency = new FacturaFurnizor(
                UUID.randomUUID(), "FCT", "BAD-FX",
                LocalDate.now(), LocalDate.now().plusDays(30), comandaId, furnizorId,
                List.of(new LinieFactura(sku, BigDecimal.TEN, "PCS", Suma.of(100.00, "RON"), new BigDecimal("0.19"))),
                Currency.getInstance("RON")
        );
        RezultatReconciliere badRes = reconciliere.reconciliaza(
                facturaSameNumberWrongCurrency, List.of(nir), comanda, Toleranta.standard(), fx);
        assertFalse(badRes.aprobata(), "100 RON invoice must NOT match 100 EUR PO");

        // Case 2: 497.65 RON invoice against 100 EUR PO (rate 4.9765) -> MUST PASS!
        FacturaFurnizor facturaCorrectFx = new FacturaFurnizor(
                UUID.randomUUID(), "FCT", "GOOD-FX",
                LocalDate.now(), LocalDate.now().plusDays(30), comandaId, furnizorId,
                List.of(new LinieFactura(sku, BigDecimal.TEN, "PCS", Suma.of(497.65, "RON"), new BigDecimal("0.19"))),
                Currency.getInstance("RON")
        );
        RezultatReconciliere goodRes = reconciliere.reconciliaza(
                facturaCorrectFx, List.of(nir), comanda, Toleranta.standard(), fx);
        assertTrue(goodRes.aprobata(), "497.65 RON invoice must match 100 EUR PO at 4.9765 rate");
    }

    @Test
    @DisplayName("OrdinPlata approval threshold converts canonical 10,000 EUR into order currency")
    void ordinPlataApprovalThresholdRespectsFx() {
        ExchangeRateService fx = offlineDeterministicFx();
        BigDecimal thresholdInRon = fx.convert(OrdinPlata.PRAG_APROBARE_DEFAULT.getValoare(), "EUR", "RON");
        Suma pragRon = new Suma(thresholdInRon, Currency.getInstance("RON")); // 49,765.00 RON

        FacturaFurnizor approvedInvoice = new FacturaFurnizor(
                UUID.randomUUID(), "FCT", "PAY-FX",
                LocalDate.now(), LocalDate.now().plusDays(30),
                IdComanda.of(UUID.randomUUID()), IdFurnizor.of(UUID.randomUUID()),
                List.of(new LinieFactura(CodMaterial.of("MAT-PAY"), BigDecimal.valueOf(100), "PCS",
                        Suma.of(600.00, "RON"), BigDecimal.ZERO)),
                Currency.getInstance("RON")
        );
        approvedInvoice.trimiteLaVerificare();
        approvedInvoice.aproba();

        // 12,000 RON (~2,411 EUR) is BELOW 10,000 EUR threshold -> allowed without prior approval
        OrdinPlata smallRonOrder = approvedInvoice.creeazaOrdinPlata(Suma.of(12000.0, "RON"), UUID.randomUUID());
        smallRonOrder.transmiteLaBanca(pragRon);

        // 55,000 RON (~11,052 EUR) is ABOVE 10,000 EUR threshold -> MUST require prior approval
        OrdinPlata largeRonOrder = approvedInvoice.creeazaOrdinPlata(Suma.of(55000.0, "RON"), UUID.randomUUID());
        assertThrows(IllegalStateException.class, () -> largeRonOrder.transmiteLaBanca(pragRon));
    }
}
