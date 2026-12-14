package ro.uaic.feaa.sdbis.supplychain.shared;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * JPA Entity for long-term cold storage of archived audit logs (OPS-01).
 * Used to prevent I/O performance degradation on active transactional table shared_audit_log.
 */
@Entity
@Table(name = "shared_audit_log_archive")
public class AuditLogArchiveEntry implements Serializable {
    private static final long serialVersionUID = 1L;


    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "timestamp", nullable = false)
    private Instant timestamp;

    @Column(name = "actiune", nullable = false, length = 255)
    private String actiune;

    @Column(name = "obiect", columnDefinition = "TEXT", nullable = false)
    private String obiect;

    protected AuditLogArchiveEntry() {}

    public AuditLogArchiveEntry(UUID id, Instant timestamp, String actiune, String obiect) {
        this.id = Objects.requireNonNull(id);
        this.timestamp = Objects.requireNonNull(timestamp);
        this.actiune = Objects.requireNonNull(actiune);
        this.obiect = Objects.requireNonNull(obiect);
    }

    public UUID getId() { return id; }
    public Instant getTimestamp() { return timestamp; }
    public String getActiune() { return actiune; }
    public String getObiect() { return obiect; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof AuditLogArchiveEntry that)) return false;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
