package ro.uaic.feaa.sdbis.supplychain.comenzi.domain;

import ro.uaic.feaa.sdbis.supplychain.shared.annotation.DomainComputationService;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Domain Service for calculating delivery date using Strategy Pattern (MovingAverage, ExponentialSmoothing, Percentile90).
 * Pure Domain: no Spring annotations!
 */
@DomainComputationService
public class EstimareLeadTimeService {

    private IMetodaEstimareLeadTime strategie;

    public EstimareLeadTimeService() {
        this.strategie = new MedieMobilaStrategy();
    }

    public EstimareLeadTimeService(IMetodaEstimareLeadTime strategie) {
        this.strategie = Objects.requireNonNull(strategie, "Strategia cannot be null");
    }

    public void setStrategie(IMetodaEstimareLeadTime s) {
        this.strategie = Objects.requireNonNull(s, "Strategia cannot be null");
    }

    public EstimareLivrare calculeazaDataLivrare(MetriciLivrareVO metrici, IstoricLivrariVO istoric) {
        Objects.requireNonNull(metrici, "metrici cannot be null");
        Objects.requireNonNull(istoric, "istoric cannot be null");
        int zile = strategie.estimeazaZile(istoric);
        LocalDate dataBaza = metrici.dataLivrarePromisa() != null ? metrici.dataLivrarePromisa() : metrici.dataComanda();
        LocalDate dataEstimata = dataBaza.plusDays(zile);
        return new EstimareLivrare(dataEstimata, strategie.getClass().getSimpleName());
    }
}
