package ro.uaic.feaa.sdbis.supplychain.comenzi.domain;

import ro.uaic.feaa.sdbis.supplychain.shared.IdFurnizor;

/**
 * Domain Layer port for verifying supplier eligibility (Figure 11).
 */
public interface IGestiuneFurnizoriAdapter {
    boolean esteFurnizorEligibil(IdFurnizor id);
}
