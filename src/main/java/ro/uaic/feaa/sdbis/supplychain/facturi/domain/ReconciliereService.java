package ro.uaic.feaa.sdbis.supplychain.facturi.domain;

import ro.uaic.feaa.sdbis.supplychain.shared.annotation.DomainService;
import ro.uaic.feaa.sdbis.supplychain.shared.fx.ExchangeRateService;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Domain Service for Three-Way Matching (Invoice vs. Order vs. NIR).
 * Supports consolidated Multi-NIR reconciliation and multi-currency FX-normalized price matching.
 */
@DomainService
public class ReconciliereService {

    /**
     * Backward-compatible reconciliation for a single NIR.
     */
    public RezultatReconciliere reconciliaza(FacturaFurnizor f, NIR nir, ComandaSummaryVO comanda, Toleranta t) {
        Objects.requireNonNull(nir, "NIR cannot be null");
        return reconciliaza(f, List.of(nir), comanda, t, null);
    }

    /**
     * Backward-compatible consolidated Multi-NIR reconciliation without FX service.
     */
    public RezultatReconciliere reconciliaza(FacturaFurnizor f, List<NIR> niruri, ComandaSummaryVO comanda, Toleranta t) {
        return reconciliaza(f, niruri, comanda, t, null);
    }

    /**
     * Consolidated Multi-NIR Three-Way Match with currency-aware unit price verification.
     * When PO line currency and Invoice line currency differ, converts the PO unit price
     * into the Invoice currency using live/historical FX rates (anchored to invoice issue date).
     */
    public RezultatReconciliere reconciliaza(
            FacturaFurnizor f,
            List<NIR> niruri,
            ComandaSummaryVO comanda,
            Toleranta t,
            ExchangeRateService fxService) {
        Objects.requireNonNull(f, "Factura cannot be null");
        Objects.requireNonNull(niruri, "Lista de NIR-uri cannot be null");
        if (niruri.isEmpty()) {
            throw new IllegalArgumentException("Lista de NIR-uri pentru reconciliere nu poate fi vida");
        }
        Objects.requireNonNull(comanda, "Comanda cannot be null");
        Objects.requireNonNull(t, "Toleranta cannot be null");

        List<String> diferente = new ArrayList<>();

        for (LinieFactura lf : f.getLinii()) {
            // 1. Verify billed quantity vs. aggregate quantity from all compliant NIRs
            BigDecimal cantNIRAgregata = BigDecimal.ZERO;
            for (NIR nir : niruri) {
                if (nir != null && nir.getStareNIR() != StareNIR.Stornat) {
                    cantNIRAgregata = cantNIRAgregata.add(nir.calculeazaCantitateReceptionata(lf.getMaterial()));
                }
            }

            if (!t.acopera(cantNIRAgregata, lf.getCantitate())) {
                diferente.add("Cantitate facturata (" + lf.getCantitate() + ") difera de cantitatea din NIR (" + cantNIRAgregata + ") pt " + lf.getMaterial());
            }

            // 2. Currency-aware unit price verification against Purchase Order
            LinieSumar ls = comanda.linii().stream()
                .filter(l -> l.material().equals(lf.getMaterial()))
                .findFirst()
                .orElse(null);

            if (ls == null) {
                diferente.add("Materialul " + lf.getMaterial() + " din factura nu exista pe comanda");
            } else {
                String invCur = lf.getPretUnitar().getMoneda() != null
                        ? lf.getPretUnitar().getMoneda().getCurrencyCode()
                        : null;
                String poCur = ls.moneda();
                BigDecimal expectedPriceInInvCurrency = ls.pretUnitar();

                if (poCur != null && !poCur.isBlank() && invCur != null && !poCur.equalsIgnoreCase(invCur)) {
                    if (fxService != null) {
                        expectedPriceInInvCurrency = fxService.convert(
                                ls.pretUnitar(), poCur, invCur, f.getDataEmitere());
                        if (!t.acopera(expectedPriceInInvCurrency, lf.getPretUnitar().getValoare())) {
                            diferente.add("Pretul facturat (" + lf.getPretUnitar().getValoare() + " " + invCur
                                    + ") difera de pretul din comanda (" + ls.pretUnitar() + " " + poCur
                                    + " ≈ " + expectedPriceInInvCurrency + " " + invCur + ") pt " + lf.getMaterial());
                        }
                    } else {
                        diferente.add("Moneda facturii (" + invCur + ") difera de moneda comenzii (" + poCur
                                + ") pt " + lf.getMaterial() + " fara conversie FX disponibila");
                    }
                } else if (!t.acopera(expectedPriceInInvCurrency, lf.getPretUnitar().getValoare())) {
                    diferente.add("Pretul facturat (" + lf.getPretUnitar().getValoare()
                            + ") difera de pretul din comanda (" + ls.pretUnitar() + ") pt " + lf.getMaterial());
                }
            }
        }

        boolean aprobata = diferente.isEmpty();
        return new RezultatReconciliere(aprobata, diferente);
    }
}
