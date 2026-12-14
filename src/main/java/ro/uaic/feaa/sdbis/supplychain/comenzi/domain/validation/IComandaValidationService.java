package ro.uaic.feaa.sdbis.supplychain.comenzi.domain.validation;

import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.ComandaAprovizionare;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.LinieComanda;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.StareComanda;

import ro.uaic.feaa.sdbis.supplychain.shared.annotation.DomainValidationService;

import java.math.BigDecimal;

/**
 * Contract for Order Domain Validation Service (ADR-003).
 * Handles complex validations, cross-entity and cross-aggregate (Supplier - Order).
 */
@DomainValidationService
public interface IComandaValidationService {

    /**
     * Valideaza consistenta integrala a comenzii de aprovizionare si eligibilitatea furnizorului.
     */
    void valideazaComanda(ComandaAprovizionare comanda, boolean furnizorEligibil);

    /**
     * Validates individual order line (quantity > 0, price > 0).
     */
    void valideazaLinie(LinieComanda linie);

    /**
     * Validates permission for transition to a target state.
     */
    void valideazaTranzitieStare(ComandaAprovizionare comanda, StareComanda stareTinta);

    /**
     * Validates goods reception operation associated with the order.
     */
    void valideazaReception(ComandaAprovizionare comanda, BigDecimal cantitateReceptionTotala);
}
