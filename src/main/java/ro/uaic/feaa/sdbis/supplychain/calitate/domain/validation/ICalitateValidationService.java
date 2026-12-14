package ro.uaic.feaa.sdbis.supplychain.calitate.domain.validation;

import ro.uaic.feaa.sdbis.supplychain.calitate.domain.Furnizor;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.InspectieCalitate;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.PlanAQL;
import ro.uaic.feaa.sdbis.supplychain.shared.Perioada;
import ro.uaic.feaa.sdbis.supplychain.shared.annotation.DomainValidationService;

/**
 * Contract for Quality & Supplier Domain Validation Service (ADR-003).
 * Handles business rules for AQL inspections, supplier compliance, and inspector allocations.
 */
@DomainValidationService
public interface ICalitateValidationService {

    /**
     * Valideaza planul de esantionare AQL raportat la marimea lotului receptionat.
     */
    void valideazaPlanAQL(PlanAQL plan, int marimeLot);

    /**
     * Valideaza programarea unei inspectii in raport cu certificarea/disponibilitatea inspectorului.
     */
    void valideazaInspectieProgramata(InspectieCalitate inspectie, Perioada valabilitateCertificareInspector);

    /**
     * Validates supplier profile and baseline compliance criteria.
     */
    void valideazaFurnizor(Furnizor furnizor);
}
