package ro.uaic.feaa.sdbis.supplychain.comenzi.domain.computation;

import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.ComandaAprovizionare;

import ro.uaic.feaa.sdbis.supplychain.shared.annotation.DomainComputationService;

import java.math.BigDecimal;

/**
 * Contract for Order Domain Computation Service (Sprint 2 - ADR-003).
 * Trateaza Entity Field Computations (totaluri, TVA, procent livrare)
 * si Entity View Computations (ComandaSummaryView).
 */
@DomainComputationService
public interface IComandaComputationService {

    /**
     * Calculates order subtotal (excluding VAT) by aggregating lines.
     */
    BigDecimal calculSubtotal(ComandaAprovizionare comanda);

    /**
     * Calculates applicable VAT for the order based on provided rate (e.g., 0.19 for 19%).
     */
    BigDecimal calculTVA(ComandaAprovizionare comanda, BigDecimal cotaTVA);

    /**
     * Calculeaza valoarea totala a comenzii incluzand TVA.
     */
    BigDecimal calculTotalCuTVA(ComandaAprovizionare comanda, BigDecimal cotaTVA);

    /**
     * Calculeaza procentul de acoperire/livrare a marfurilor (0.0 - 100.0%).
     */
    double calculProcentLivrare(ComandaAprovizionare comanda);

    /**
     * Genereaza o proiectie sumarizata (Entity View Computation) a comenzii.
     */
    ComandaSummaryView genereazaSumar(ComandaAprovizionare comanda, BigDecimal cotaTVA);
}
