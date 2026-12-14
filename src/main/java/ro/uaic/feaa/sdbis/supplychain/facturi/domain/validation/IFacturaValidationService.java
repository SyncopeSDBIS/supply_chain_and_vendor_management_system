package ro.uaic.feaa.sdbis.supplychain.facturi.domain.validation;

import ro.uaic.feaa.sdbis.supplychain.facturi.domain.ComandaSummaryVO;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.FacturaFurnizor;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.NIR;

import ro.uaic.feaa.sdbis.supplychain.shared.annotation.DomainValidationService;

import java.math.BigDecimal;

/**
 * Contract for Invoicing & Reconciliation Domain Validation Service (ADR-003).
 * Respecta izolarea stricta a Bounded Context-ului facturi (ADR-011).
 */
@DomainValidationService
public interface IFacturaValidationService {

    /**
     * Validates basic data upon supplier invoice registration.
     */
    void valideazaFacturaInregistrare(FacturaFurnizor factura);

    /**
     * Validates 3-Way Match reconciliation (Order vs NIR vs Invoice) per configured tolerance.
     */
    void valideaza3WayMatch(FacturaFurnizor factura, NIR nir, ComandaSummaryVO comanda, double tolerantaProcentualaMax);

    /**
     * Valideaza emiterea unui ordin de plata in raport cu starea facturii si restul de plata.
     */
    void valideazaOrdinPlata(FacturaFurnizor factura, BigDecimal sumaPlata);
}
