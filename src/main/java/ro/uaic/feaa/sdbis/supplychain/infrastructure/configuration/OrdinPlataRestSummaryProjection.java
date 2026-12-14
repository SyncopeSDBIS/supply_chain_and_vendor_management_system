package ro.uaic.feaa.sdbis.supplychain.infrastructure.configuration;

import org.springframework.data.rest.core.config.Projection;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.OrdinPlata;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.StareOrdinPlata;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.Suma;

import java.time.Instant;
import java.util.UUID;

@Projection(name = "summary", types = { OrdinPlata.class })
public interface OrdinPlataRestSummaryProjection {
    UUID getIdOrdin();
    UUID getFacturaId();
    Suma getSuma();
    StareOrdinPlata getStareOrdin();
    String getReferintaBancara();
    Instant getDataExecutie();
}
