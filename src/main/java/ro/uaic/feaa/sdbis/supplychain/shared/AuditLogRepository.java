package ro.uaic.feaa.sdbis.supplychain.shared;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.rest.core.annotation.RepositoryRestResource;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
@RepositoryRestResource(collectionResourceRel = "audit-data", path = "audit-data")
public interface AuditLogRepository extends JpaRepository<AuditLogEntry, UUID> {
    Page<AuditLogEntry> findAllByOrderByTimestampDesc(Pageable pageable);

    @Query("SELECT a FROM AuditLogEntry a WHERE a.obiect LIKE %:referinta% OR a.actiune LIKE %:referinta% ORDER BY a.timestamp DESC")
    Page<AuditLogEntry> findByReferinta(@Param("referinta") String referinta, Pageable pageable);

    @Query("SELECT a FROM AuditLogEntry a WHERE a.obiect LIKE %:referinta% OR a.actiune LIKE %:referinta% ORDER BY a.timestamp DESC")
    List<AuditLogEntry> findByReferintaList(@Param("referinta") String referinta);
}
