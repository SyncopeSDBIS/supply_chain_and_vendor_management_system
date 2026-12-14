package ro.uaic.feaa.sdbis.supplychain.shared.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import ro.uaic.feaa.sdbis.supplychain.shared.DomainEvent;
import ro.uaic.feaa.sdbis.supplychain.shared.StoredDomainEvent;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Enterprise AMQP Event Publisher for Transactional Outbox integration (ADR-004, AMQP-01).
 * Routes domain events to the RabbitMQ topic exchange based on event type prefix.
 * Emits CorrelationData and synchronously awaits publisher confirms and mandatory returns.
 */
@Component
public class AmqpEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(AmqpEventPublisher.class);
    private static final long CONFIRM_TIMEOUT_SECONDS = 3L;

    private final RabbitTemplate rabbitTemplate;

    @Value("${supplychain.rabbitmq.enabled:false}")
    private boolean rabbitMqEnabled;

    public AmqpEventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publishEvent(StoredDomainEvent event) {
        publishEvent(event, new CorrelationData(event.eventId().toString()));
    }

    public void publishEvent(StoredDomainEvent event, CorrelationData correlationData) {
        if (!rabbitMqEnabled) {
            log.debug("[AMQP Outbox Dispatch] RabbitMQ publishing disabled. Skipping event {}", event.eventId());
            return;
        }
        String routingKey = determineRoutingKey(event.eventType());
        publishAndConfirm(routingKey, event, event.eventId(), correlationData, "outbox");
    }

    public void publishDomainEvent(DomainEvent event) {
        publishDomainEvent(event, new CorrelationData(event.eventId().toString()));
    }

    public void publishDomainEvent(DomainEvent event, CorrelationData correlationData) {
        if (!rabbitMqEnabled) {
            log.debug("[AMQP Direct Dispatch] RabbitMQ publishing disabled. Skipping domain event {}", event.eventId());
            return;
        }
        String routingKey = determineRoutingKey(event.getClass().getSimpleName());
        publishAndConfirm(routingKey, event, event.eventId(), correlationData, "domain");
    }

    private void publishAndConfirm(String routingKey,
                                   Object payload,
                                   UUID eventId,
                                   CorrelationData correlationData,
                                   String kind) {
        try {
            if (correlationData != null) {
                rabbitTemplate.convertAndSend(RabbitMqConfig.EXCHANGE_NAME, routingKey, payload, correlationData);
                CorrelationData.Confirm confirm = correlationData.getFuture().get(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                if (confirm == null || !confirm.isAck()) {
                    String reason = (confirm != null && confirm.getReason() != null) ? confirm.getReason() : "Broker NACK";
                    throw new IllegalStateException("RabbitMQ publisher confirm NACK pentru evenimentul " + eventId + ": " + reason);
                }
                if (correlationData.getReturned() != null) {
                    throw new IllegalStateException("Mesaj nerutabil returnat de broker (mandatory return) pentru evenimentul "
                            + eventId + ": " + correlationData.getReturned().getReplyText());
                }
            } else {
                rabbitTemplate.convertAndSend(RabbitMqConfig.EXCHANGE_NAME, routingKey, payload);
            }
            log.info("[AMQP {} Dispatch] Confirmed event {} to exchange {} with key {}",
                    kind, eventId, RabbitMqConfig.EXCHANGE_NAME, routingKey);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Intrerupere la asteptarea confirmarii RabbitMQ pentru evenimentul: " + eventId, ie);
        } catch (Exception e) {
            log.error("[AMQP Broker Failure] Failed to dispatch {} event {} to RabbitMQ: {}",
                    kind, eventId, e.getMessage());
            throw new RuntimeException("Eroare la publicarea in brokerul RabbitMQ pentru evenimentul: " + eventId, e);
        }
    }

    private String determineRoutingKey(String eventType) {
        String lower = eventType.toLowerCase();
        if (lower.contains("comanda") || lower.contains("order")) {
            return "comenzi." + lower;
        } else if (lower.contains("furnizor") || lower.contains("inspectie") || lower.contains("ncr") || lower.contains("supplier") || lower.contains("calitate")) {
            return "calitate." + lower;
        } else if (lower.contains("factura") || lower.contains("plata") || lower.contains("nir") || lower.contains("invoice")) {
            return "facturi." + lower;
        }
        return "shared." + lower;
    }
}
