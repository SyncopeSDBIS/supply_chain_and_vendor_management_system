package ro.uaic.feaa.sdbis.supplychain.shared;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/**
 * Common contract for all domain events across the system.
 */
public interface DomainEvent extends Serializable {
    UUID eventId();
    Instant occurredOn();
}
