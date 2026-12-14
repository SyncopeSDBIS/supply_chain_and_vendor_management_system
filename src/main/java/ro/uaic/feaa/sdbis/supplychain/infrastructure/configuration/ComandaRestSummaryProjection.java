package ro.uaic.feaa.sdbis.supplychain.infrastructure.configuration;

import org.springframework.data.rest.core.config.Projection;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.ComandaAprovizionare;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.StareComanda;
import ro.uaic.feaa.sdbis.supplychain.shared.IdComanda;

import java.time.LocalDate;

@Projection(name = "summary", types = { ComandaAprovizionare.class })
public interface ComandaRestSummaryProjection {
    IdComanda getId();
    String getNumarComanda();
    String getDepozit();
    StareComanda getStareComanda();
    LocalDate getDataComanda();
    LocalDate getDataLivrareCeruta();
}
