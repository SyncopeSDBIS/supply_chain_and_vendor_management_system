package ro.uaic.feaa.sdbis.supplychain.shared;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Port for immutable (append-only) logging of access and critical actions
 * si trasabilitatii modificarilor operationale (Sprint 2 - ADR-003, GDPR, NIS2).
 */
public interface IJurnalAudit {

    /**
     * Logs access or critical action.
     */
    void inregistreazaAcces(String actiune, String obiect);

    /**
     * Ensures traceability of state transitions and operational changes (Audit Service).
     */
    void inregistreazaModificare(String entitate, String id, String stareVeche, String stareNoua);

    /**
     * Logs operational business events for auditability.
     */
    void inregistreazaEvenimentOperational(String categorie, String referinta, String detalii);

    /**
     * Arhiveaza inregistrari vechi de audit din shared_audit_log in shared_audit_log_archive (cold-storage, OPS-01).
     * Executes in atomic batches to prevent table lockups at high data volume.
     */
    int arhiveazaLoguriVechi(Instant cutoff, int batchSize);

    /**
     * Consultare paginata a jurnalului de audit (filtru optional dupa referinta).
     */
    Page<AuditLogEntry> interogheazaAudit(String filter, Pageable pageable);

    /**
     * Obtine o inregistrare de audit dupa ID.
     */
    Optional<AuditLogEntry> obtineAuditEntry(UUID id);
}
