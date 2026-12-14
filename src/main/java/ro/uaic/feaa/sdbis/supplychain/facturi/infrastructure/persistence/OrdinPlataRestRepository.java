package ro.uaic.feaa.sdbis.supplychain.facturi.infrastructure.persistence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.data.rest.core.annotation.RepositoryRestResource;
import org.springframework.data.rest.core.annotation.RestResource;
import org.springframework.stereotype.Repository;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.OrdinPlata;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.StareOrdinPlata;

import java.util.List;
import java.util.UUID;

@Repository
@RepositoryRestResource(collectionResourceRel = "ordine-plata-data", path = "ordine-plata-data")
public interface OrdinPlataRestRepository extends JpaRepository<OrdinPlata, UUID> {

    @RestResource(path = "by-status", rel = "by-status")
    Page<OrdinPlata> findByStareOrdin(@Param("stare") StareOrdinPlata stare, Pageable pageable);

    @RestResource(path = "by-invoice", rel = "by-invoice")
    List<OrdinPlata> findByFacturaId(@Param("facturaId") UUID facturaId);

    @RestResource(path = "by-reference", rel = "by-reference")
    Page<OrdinPlata> findByReferintaBancaraContainingIgnoreCase(@Param("ref") String ref, Pageable pageable);
}
