package ro.uaic.feaa.sdbis.supplychain.calitate.infrastructure.persistence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.data.rest.core.annotation.RepositoryRestResource;
import org.springframework.data.rest.core.annotation.RestResource;
import org.springframework.stereotype.Repository;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.InspectieCalitate;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.StareInspectie;

import java.util.UUID;

@Repository
@RepositoryRestResource(collectionResourceRel = "inspectii-data", path = "inspectii-data")
public interface InspectieRestRepository extends JpaRepository<InspectieCalitate, UUID> {

    @RestResource(path = "by-status", rel = "by-status")
    Page<InspectieCalitate> findByStareInspectie(@Param("stare") StareInspectie stare, Pageable pageable);
}
