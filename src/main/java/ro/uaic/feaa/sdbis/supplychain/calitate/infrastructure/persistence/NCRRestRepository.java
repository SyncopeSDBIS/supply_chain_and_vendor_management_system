package ro.uaic.feaa.sdbis.supplychain.calitate.infrastructure.persistence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.data.rest.core.annotation.RepositoryRestResource;
import org.springframework.data.rest.core.annotation.RestResource;
import org.springframework.stereotype.Repository;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.RaportNeconformitate;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.StareNCR;

import java.util.UUID;

@Repository
@RepositoryRestResource(collectionResourceRel = "ncr-data", path = "ncr-data")
public interface NCRRestRepository extends JpaRepository<RaportNeconformitate, UUID> {

    @RestResource(path = "by-status", rel = "by-status")
    Page<RaportNeconformitate> findByStareNCR(@Param("stare") StareNCR stare, Pageable pageable);

    @RestResource(path = "by-root-cause", rel = "by-root-cause")
    Page<RaportNeconformitate> findByCauzaRadacinaContainingIgnoreCase(@Param("q") String q, Pageable pageable);
}
