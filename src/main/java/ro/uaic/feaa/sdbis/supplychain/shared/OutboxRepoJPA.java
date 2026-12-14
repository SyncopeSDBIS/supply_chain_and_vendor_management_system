package ro.uaic.feaa.sdbis.supplychain.shared;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Repository
public class OutboxRepoJPA extends AbstractRepositoryJPA<OutboxEventEntity, UUID> implements OutboxRepo {

    private static final Logger log = LoggerFactory.getLogger(OutboxRepoJPA.class);

    private final ObjectMapper objectMapper;
    private volatile Boolean h2Database;

    public OutboxRepoJPA(@Autowired(required = false) ObjectMapper objectMapper) {
        super(OutboxEventEntity.class);
        if (objectMapper != null) {
            this.objectMapper = objectMapper;
        } else {
            this.objectMapper = new ObjectMapper();
            this.objectMapper.registerModule(new JavaTimeModule());
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void saveEvent(DomainEvent e) {
        String payload;
        try {
            payload = objectMapper.writeValueAsString(e);
        } catch (Exception ex) {
            throw new IllegalStateException("Eroare serializare eveniment outbox: " + e.getClass().getName(), ex);
        }

        OutboxEventEntity entity = new OutboxEventEntity(
            e.eventId(), e.occurredOn() != null ? e.occurredOn() : Instant.now(), e.getClass().getName(), payload
        );
        em.persist(entity);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @SuppressWarnings("unchecked")
    public List<DomainEvent> pollUnpublishedEvents() {
        String sql = isH2Database()
                ? "SELECT * FROM shared_outbox WHERE published = false ORDER BY timestamp ASC LIMIT 100 FOR UPDATE"
                : "SELECT * FROM shared_outbox WHERE published = false ORDER BY timestamp ASC LIMIT 100 FOR UPDATE SKIP LOCKED";
        List<OutboxEventEntity> list = em.createNativeQuery(sql, OutboxEventEntity.class)
                .getResultList();

        List<DomainEvent> events = new ArrayList<>();
        for (OutboxEventEntity entity : list) {
            DomainEvent de = null;
            if (entity.getPayload() != null && !entity.getPayload().isBlank()) {
                try {
                    String eventTypeName = entity.getEventType();
                    // Deserialization security: Domain package whitelist and load without static initialization
                    if (eventTypeName != null && eventTypeName.startsWith("ro.uaic.feaa.sdbis.supplychain.")) {
                        ClassLoader cl = Thread.currentThread().getContextClassLoader();
                        Class<?> clazz = Class.forName(eventTypeName, false, cl != null ? cl : getClass().getClassLoader());
                        if (DomainEvent.class.isAssignableFrom(clazz)) {
                            Object obj = objectMapper.readValue(entity.getPayload(), clazz);
                            if (obj instanceof DomainEvent d) {
                                de = d;
                            }
                        }
                    } else {
                        log.warn("[Outbox Security Warning] Tipul de eveniment '{}' nu apartine pachetului whitelist.", eventTypeName);
                    }
                } catch (Exception ex) {
                    log.warn("[Outbox] Error deserializing event {} (type: {}): {}",
                            entity.getEventId(), entity.getEventType(), ex.getMessage());
                }
            }

            if (de == null) {
                de = new StoredDomainEvent(entity.getEventId(), entity.getOccurredOn(), entity.getEventType(), entity.getPayload());
            }
            events.add(de);
        }
        return events;
    }

    @Override
    @Transactional
    public void markAsPublished(UUID eventId) {
        OutboxEventEntity entity = em.find(OutboxEventEntity.class, eventId);
        if (entity != null) {
            entity.setPublished(true);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public int purgePublishedEventsOlderThan(Instant cutoff) {
        return em.createQuery("DELETE FROM OutboxEventEntity o WHERE o.published = true AND o.occurredOn < :cutoff")
            .setParameter("cutoff", cutoff)
            .executeUpdate();
    }

    @Override
    public List<OutboxEventEntity> findOutboxEvents(Boolean published, int page, int size) {
        StringBuilder jpql = new StringBuilder("SELECT o FROM OutboxEventEntity o");
        if (published != null) {
            jpql.append(" WHERE o.published = :pub");
        }
        jpql.append(" ORDER BY o.occurredOn DESC");
        var query = em.createQuery(jpql.toString(), OutboxEventEntity.class);
        if (published != null) {
            query.setParameter("pub", published);
        }
        query.setFirstResult(Math.max(0, page) * Math.max(1, size));
        query.setMaxResults(Math.max(1, size));
        return query.getResultList();
    }

    @Override
    public long countOutboxEvents(Boolean published) {
        StringBuilder jpql = new StringBuilder("SELECT COUNT(o) FROM OutboxEventEntity o");
        if (published != null) {
            jpql.append(" WHERE o.published = :pub");
        }
        var query = em.createQuery(jpql.toString(), Long.class);
        if (published != null) {
            query.setParameter("pub", published);
        }
        Long count = query.getSingleResult();
        return count != null ? count : 0L;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void resetForRetry(UUID eventId) {
        OutboxEventEntity entity = em.find(OutboxEventEntity.class, eventId);
        if (entity != null) {
            entity.setPublished(false);
            em.merge(entity);
        }
    }

    private boolean isH2Database() {
        Boolean cached = this.h2Database;
        if (cached != null) {
            return cached;
        }
        boolean detected = Boolean.TRUE.equals(em.unwrap(org.hibernate.Session.class).doReturningWork(connection -> {
            String product = connection.getMetaData().getDatabaseProductName();
            return product != null && product.toLowerCase(Locale.ROOT).contains("h2");
        }));
        this.h2Database = detected;
        return detected;
    }
}
