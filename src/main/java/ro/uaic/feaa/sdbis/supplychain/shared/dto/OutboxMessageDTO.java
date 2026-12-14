package ro.uaic.feaa.sdbis.supplychain.shared.dto;

import ro.uaic.feaa.sdbis.supplychain.shared.OutboxEventEntity;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/**
 * Immutable DTO for transactional outbox monitoring (FIX REST-FAZA-3).
 */
public record OutboxMessageDTO(
        UUID eventId,
        Instant occurredOn,
        String eventType,
        String payload,
        boolean published
) implements Serializable {

    public static OutboxMessageDTO fromEntity(OutboxEventEntity e) {
        if (e == null) return null;
        return new OutboxMessageDTO(
                e.getEventId(),
                e.getOccurredOn(),
                e.getEventType(),
                e.getPayload(),
                e.isPublished()
        );
    }
}
