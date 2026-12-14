package ro.uaic.feaa.sdbis.supplychain.shared;

/**
 * Port for retrieving supplier performance metrics (ADR-002 Inversion of Control).
 * Implemented by Comenzi module and consumed by Calitate module without circular coupling.
 */
public interface IPerformantaLivrariAdapter {
    PerformantaLivrariVO obtinePerformanta(IdFurnizor furnizorId, Perioada luna);
}

