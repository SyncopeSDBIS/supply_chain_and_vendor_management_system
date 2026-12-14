package ro.uaic.feaa.sdbis.supplychain.shared;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Port for persisting and publishing events per Transactional Outbox pattern.
 */
public interface OutboxRepo {
    void saveEvent(DomainEvent e);
    List<DomainEvent> pollUnpublishedEvents();
    void markAsPublished(UUID eventId);
    int purgePublishedEventsOlderThan(Instant cutoff);
    List<OutboxEventEntity> findOutboxEvents(Boolean published, int page, int size);
    long countOutboxEvents(Boolean published);
    void resetForRetry(UUID eventId);
}
