package ro.uaic.feaa.sdbis.supplychain.comenzi.infrastructure;

import org.springframework.stereotype.Component;
import ro.uaic.feaa.sdbis.supplychain.calitate.api.ICalitateModuleApi;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.IGestiuneFurnizoriAdapter;
import ro.uaic.feaa.sdbis.supplychain.shared.IdFurnizor;

/**
 * Adapter from Comenzi to Calitate (Figure 11).
 * Consumes public contract ICalitateModuleApi per Modular Monolith rules.
 */
@Component
public class GestiuneFurnizoriAdapterRest implements IGestiuneFurnizoriAdapter {

    private final ICalitateModuleApi calitateApi;

    public GestiuneFurnizoriAdapterRest(ICalitateModuleApi calitateApi) {
        this.calitateApi = calitateApi;
    }

    @Override
    public boolean esteFurnizorEligibil(IdFurnizor id) {
        return calitateApi.esteFurnizorEligibilPentruComenzi(id.getValue());
    }
}
