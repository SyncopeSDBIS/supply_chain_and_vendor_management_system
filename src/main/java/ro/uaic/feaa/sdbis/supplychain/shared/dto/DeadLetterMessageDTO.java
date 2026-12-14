package ro.uaic.feaa.sdbis.supplychain.shared.dto;

import ro.uaic.feaa.sdbis.supplychain.shared.DeadLetterMessageEntity;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/**
 * Immutable DTO representing a dead-letter message to prevent JPA entity leakage in the presentation layer (FIX REST-P0-04).
 */
public record DeadLetterMessageDTO(
        UUID id,
        String consumerId,
        String routingKey,
        String payload,
        String errorMessage,
        Instant failedAt,
        boolean retried,
        Instant retriedAt
) implements Serializable {

    public static DeadLetterMessageDTO fromEntity(DeadLetterMessageEntity entity) {
        if (entity == null) {
            return null;
        }
        return new DeadLetterMessageDTO(
                entity.getId(),
                entity.getConsumerId(),
                entity.getRoutingKey(),
                entity.getPayload(),
                entity.getErrorMessage(),
                entity.getFailedAt(),
                entity.isRetried(),
                entity.getRetriedAt()
        );
    }
}
