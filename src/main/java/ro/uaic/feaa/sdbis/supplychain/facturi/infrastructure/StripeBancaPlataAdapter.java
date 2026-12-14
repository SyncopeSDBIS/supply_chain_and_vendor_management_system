package ro.uaic.feaa.sdbis.supplychain.facturi.infrastructure;

import com.stripe.exception.StripeException;
import com.stripe.model.PaymentIntent;
import com.stripe.net.RequestOptions;
import com.stripe.param.PaymentIntentCreateParams;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.IBancaPlataProvider;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.OrdinPlata;
import ro.uaic.feaa.sdbis.supplychain.shared.IJurnalAudit;

import java.math.RoundingMode;
import java.util.Currency;
import java.util.UUID;

/**
 * Adapter for transmitting payments to the bank via Stripe Sandbox (ADR-010).
 * Calls Stripe API (PaymentIntent) attaching idOrdin and facturaId in metadata,
 * si inregistreaza operatiunea in jurnalul de audit.
 */
@Component
public class StripeBancaPlataAdapter implements IBancaPlataProvider {

    private static final Logger log = LoggerFactory.getLogger(StripeBancaPlataAdapter.class);

    private final IJurnalAudit jurnalAudit;
    private final StripeProperties stripeProperties;

    public StripeBancaPlataAdapter(IJurnalAudit jurnalAudit, StripeProperties stripeProperties) {
        this.jurnalAudit = jurnalAudit;
        this.stripeProperties = stripeProperties;
    }

    @Override
    public boolean transmiteOrdinPlata(OrdinPlata ordin, String ibanDestinatar) {
        Currency moneda = ordin.getSuma().getMoneda();
        int fractionDigits = Math.max(0, moneda.getDefaultFractionDigits());
        long amountInMinorUnits = ordin.getSuma().getValoare()
                .movePointRight(fractionDigits)
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact();
        String currency = moneda.getCurrencyCode().toLowerCase();
        String bankTransferRef;

        try {
            if (!stripeProperties.isSimulationMode()) {
                String apiKey = stripeProperties.getApiKey();
                if (apiKey == null || apiKey.isBlank()) {
                    throw new IllegalStateException("STRIPE_API_KEY nu este configurat pentru modul real.");
                }
                PaymentIntentCreateParams params = PaymentIntentCreateParams.builder()
                        .setAmount(amountInMinorUnits)
                        .setCurrency(currency)
                        .putMetadata("idOrdin", ordin.getIdOrdin().toString())
                        .putMetadata("facturaId", ordin.getFacturaId().toString())
                        .putMetadata("ibanDestinatar", ibanDestinatar)
                        .setDescription("Plata Furnizor - Ordin " + ordin.getIdOrdin())
                        .build();

                // FIX CONC-CRIT-01 / HIGH-06: Per-request apiKey & timeouts + IdempotencyKey (zero global static state)
                RequestOptions options = RequestOptions.builder()
                        .setApiKey(apiKey)
                        .setConnectTimeout(5_000)
                        .setReadTimeout(10_000)
                        .setIdempotencyKey("pi-ordin-" + ordin.getIdOrdin())
                        .build();

                PaymentIntent intent = PaymentIntent.create(params, options);
                bankTransferRef = intent.getId();
            } else {
                bankTransferRef = "pi_sandbox_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            }
        } catch (StripeException e) {
            log.error("[Stripe Gateway Error] Transmitere plata esuata pentru ordinul {}: {}", ordin.getIdOrdin(),
                    e.getMessage());
            jurnalAudit.inregistreazaAcces("TRANSMITERE_BANCA_STRIPE_ESUATA",
                    "Ordin: " + ordin.getIdOrdin() + " | Factura: " + ordin.getFacturaId() + " | Eroare: "
                            + e.getMessage());
            return false;
        }

        ordin.ataseazaReferintaBancara(bankTransferRef);

        log.info("[Stripe Sandbox] Transmitting payment order {} | Sum: {} {} | Dest IBAN: {} | Bank Ref: {}",
                ordin.getIdOrdin(), ordin.getSuma().getValoare(), ordin.getSuma().getMoneda(), ibanDestinatar,
                bankTransferRef);

        jurnalAudit.inregistreazaAcces("TRANSMITERE_BANCA_STRIPE",
                "Ordin: " + ordin.getIdOrdin() + " | Factura: " + ordin.getFacturaId() + " | Ref: " + bankTransferRef
                        + " | Dest: " + ibanDestinatar);

        return true;
    }
}
