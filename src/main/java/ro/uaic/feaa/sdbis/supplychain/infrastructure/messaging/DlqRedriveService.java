package ro.uaic.feaa.sdbis.supplychain.infrastructure.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ro.uaic.feaa.sdbis.supplychain.shared.DeadLetterMessageEntity;
import ro.uaic.feaa.sdbis.supplychain.shared.IDeadLetterParkingLotRepo;
import ro.uaic.feaa.sdbis.supplychain.shared.annotation.InfrastructureService;
import ro.uaic.feaa.sdbis.supplychain.shared.messaging.RabbitMqConfig;

import java.nio.charset.StandardCharsets;
import java.util.NoSuchElementException;
import java.util.UUID;

/**
 * Shared service for re-driving poison messages archived in the DLQ Parking Lot back into RabbitMQ (HIGH-03).
 */
@Service
@InfrastructureService
public class DlqRedriveService {

    private static final Logger log = LoggerFactory.getLogger(DlqRedriveService.class);

    private final IDeadLetterParkingLotRepo dlqRepo;
    private final RabbitTemplate rabbitTemplate;

    @Autowired
    public DlqRedriveService(IDeadLetterParkingLotRepo dlqRepo,
                             @Autowired(required = false) RabbitTemplate rabbitTemplate) {
        this.dlqRepo = dlqRepo;
        this.rabbitTemplate = rabbitTemplate;
    }

    @Transactional
    public DeadLetterMessageEntity redrive(UUID id) {
        DeadLetterMessageEntity entity = dlqRepo.gasesteDupaId(id)
                .orElseThrow(() -> new NoSuchElementException("Mesajul DLQ nu a fost gasit: " + id));
        if (entity.isRetried()) {
            throw new IllegalStateException("Mesajul DLQ a fost deja retransmis pentru procesare: " + id);
        }
        if (rabbitTemplate == null) {
            throw new IllegalStateException("RabbitTemplate indisponibil; mesajul DLQ nu poate fi republicat in broker.");
        }

        String targetRoutingKey = resolveTargetRoutingKey(entity.getRoutingKey());
        byte[] body = (entity.getPayload() != null ? entity.getPayload() : "{}").getBytes(StandardCharsets.UTF_8);

        MessageProperties props = new MessageProperties();
        props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        props.setContentEncoding(StandardCharsets.UTF_8.name());
        props.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        props.setHeader("x-dlq-redrive-id", id.toString());

        rabbitTemplate.send(RabbitMqConfig.EXCHANGE_NAME, targetRoutingKey, new Message(body, props));

        entity.markRetried();
        dlqRepo.save(entity);
        log.info("[AMQP DLQ Redrive] Mesajul {} a fost republicat in '{}' cu routingKey='{}'.",
                id, RabbitMqConfig.EXCHANGE_NAME, targetRoutingKey);
        return entity;
    }

    private String resolveTargetRoutingKey(String dlqRoutingKey) {
        if (dlqRoutingKey == null || dlqRoutingKey.isBlank()) {
            return "shared.redrive";
        }
        String trimmed = dlqRoutingKey.trim();
        if (trimmed.startsWith("dlq.")) {
            String module = trimmed.substring(4);
            if ("comenzi".equals(module) || "calitate".equals(module)
                    || "facturi".equals(module) || "shared".equals(module)) {
                return module + ".redrive";
            }
            return "shared.redrive";
        }
        return trimmed;
    }
}
