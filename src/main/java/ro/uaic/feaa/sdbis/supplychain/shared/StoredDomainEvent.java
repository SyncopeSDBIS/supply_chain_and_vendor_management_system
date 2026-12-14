package ro.uaic.feaa.sdbis.supplychain.shared;

import java.time.Instant;
import java.util.UUID;

/**
 * Generic representation or fallback for domain events stored in Outbox/Inbox.
 */
public record StoredDomainEvent(
    UUID eventId,
    Instant occurredOn,
    String eventType,
    String payload
) implements DomainEvent {}
