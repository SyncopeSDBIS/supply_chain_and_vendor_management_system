package ro.uaic.feaa.sdbis.supplychain.comenzi.domain;

import ro.uaic.feaa.sdbis.supplychain.shared.CodMaterial;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure domain calculator for supplier price compliance (HIGH-04).
 * Compares order unit prices in the evaluated period against the supplier's baseline unit price per material
 * (with 5% tolerance) and rejects refused or zero-priced orders.
 */
public final class PretConformitateCalculator {

    private static final BigDecimal PRICE_TOLERANCE_RATIO = new BigDecimal("0.05");

    private PretConformitateCalculator() {
    }

    public static BigDecimal calculeazaConformitatePret(
            List<ComandaAprovizionare> toateComenzile,
            List<ComandaAprovizionare> comenziPerioada) {
        if (comenziPerioada == null || comenziPerioada.isEmpty()) {
            return BigDecimal.valueOf(100.0);
        }

        // Establish earliest valid baseline unit price per material across supplier history
        Map<CodMaterial, BigDecimal> pretReferintaPerMaterial = new HashMap<>();
        if (toateComenzile != null) {
            toateComenzile.stream()
                    .filter(c -> c.getStareComanda() != StareComanda.Refuzat && c.getStareComanda() != StareComanda.Anulat)
                    .sorted(Comparator.comparing(
                            ComandaAprovizionare::getDataComanda,
                            Comparator.nullsLast(Comparator.naturalOrder())))
                    .forEach(c -> {
                        for (LinieComanda linie : c.getLinii()) {
                            if (linie.getPretUnitar() != null
                                    && linie.getPretUnitar().getValoare() != null
                                    && linie.getPretUnitar().getValoare().compareTo(BigDecimal.ZERO) > 0) {
                                pretReferintaPerMaterial.putIfAbsent(
                                        linie.getMaterial(), linie.getPretUnitar().getValoare());
                            }
                        }
                    });
        }

        int conforme = 0;
        for (ComandaAprovizionare c : comenziPerioada) {
            if (isOrderPriceCompliant(c, pretReferintaPerMaterial)) {
                conforme++;
            }
        }

        return BigDecimal.valueOf(conforme)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(comenziPerioada.size()), 2, RoundingMode.HALF_UP);
    }

    private static boolean isOrderPriceCompliant(
            ComandaAprovizionare comanda,
            Map<CodMaterial, BigDecimal> pretReferintaPerMaterial) {
        if (comanda.getStareComanda() == StareComanda.Refuzat || comanda.getLinii().isEmpty()) {
            return false;
        }
        for (LinieComanda linie : comanda.getLinii()) {
            if (linie.getPretUnitar() == null || linie.getPretUnitar().getValoare() == null
                    || linie.getPretUnitar().getValoare().compareTo(BigDecimal.ZERO) <= 0) {
                return false;
            }
            BigDecimal pretActual = linie.getPretUnitar().getValoare();
            BigDecimal pretReferinta = pretReferintaPerMaterial.get(linie.getMaterial());
            if (pretReferinta != null && pretReferinta.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal diff = pretActual.subtract(pretReferinta).abs();
                BigDecimal toleranta = pretReferinta.multiply(PRICE_TOLERANCE_RATIO);
                if (diff.compareTo(toleranta) > 0) {
                    return false;
                }
            }
        }
        return true;
    }
}
