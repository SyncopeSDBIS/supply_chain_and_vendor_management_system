package ro.uaic.feaa.sdbis.supplychain.shared.dto;

import ro.uaic.feaa.sdbis.supplychain.shared.AuditLogEntry;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/**
 * Immutable DTO representing an audit log entry to prevent JPA entity leakage in the presentation layer (FIX REST-P0-04).
 */
public record AuditLogEntryDTO(
        UUID id,
        Instant timestamp,
        String actiune,
        String obiect
) implements Serializable {

    public static AuditLogEntryDTO fromEntity(AuditLogEntry entry) {
        if (entry == null) {
            return null;
        }
        return new AuditLogEntryDTO(
                entry.getId(),
                entry.getTimestamp(),
                entry.getActiune(),
                entry.getObiect()
        );
    }
}
