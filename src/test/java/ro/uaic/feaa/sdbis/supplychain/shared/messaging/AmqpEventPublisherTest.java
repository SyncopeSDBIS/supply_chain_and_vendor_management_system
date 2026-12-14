package ro.uaic.feaa.sdbis.supplychain.shared.messaging;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import ro.uaic.feaa.sdbis.supplychain.shared.DomainEvent;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;

@DisplayName("Messaging - AmqpEventPublisher Resilience Tests")
public class AmqpEventPublisherTest {

    private final RabbitTemplate rabbitTemplate = Mockito.mock(RabbitTemplate.class);
    private final AmqpEventPublisher publisher = new AmqpEventPublisher(rabbitTemplate);

    record TestDomainEvent(UUID eventId, Instant occurredOn, String info) implements DomainEvent {}

    @Test
    @DisplayName("AMQP Resilience: Re-throws exception on broker failure to prevent premature Outbox acknowledgment")
    void testRethrowsExceptionWhenBrokerFails() {
        ReflectionTestUtils.setField(publisher, "rabbitMqEnabled", true);
        doThrow(new AmqpException("Broker connection refused"))
                .when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class));
        doThrow(new AmqpException("Broker connection refused"))
                .when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class), any(CorrelationData.class));

        TestDomainEvent event = new TestDomainEvent(UUID.randomUUID(), Instant.now(), "Order1");

        assertThrows(RuntimeException.class, () -> publisher.publishDomainEvent(event));
    }

    @Test
    @DisplayName("AMQP Publisher Confirms: Succeeds only when broker returns positive ACK")
    void testPublisherConfirmAckSucceeds() {
        ReflectionTestUtils.setField(publisher, "rabbitMqEnabled", true);
        doAnswer(invocation -> {
            CorrelationData cd = invocation.getArgument(3);
            cd.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class), any(CorrelationData.class));

        TestDomainEvent event = new TestDomainEvent(UUID.randomUUID(), Instant.now(), "OrderAck");
        assertDoesNotThrow(() -> publisher.publishDomainEvent(event));
    }

    @Test
    @DisplayName("AMQP Publisher Confirms: Throws when broker returns NACK or mandatory return")
    void testPublisherConfirmNackAndReturnThrow() {
        ReflectionTestUtils.setField(publisher, "rabbitMqEnabled", true);
        doAnswer(invocation -> {
            CorrelationData cd = invocation.getArgument(3);
            cd.getFuture().complete(new CorrelationData.Confirm(false, "queue full"));
            return null;
        }).when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class), any(CorrelationData.class));

        TestDomainEvent eventNack = new TestDomainEvent(UUID.randomUUID(), Instant.now(), "OrderNack");
        assertThrows(RuntimeException.class, () -> publisher.publishDomainEvent(eventNack));

        doAnswer(invocation -> {
            CorrelationData cd = invocation.getArgument(3);
            cd.setReturned(new ReturnedMessage(new Message(new byte[0]), 312, "NO_ROUTE", "supplychain.events", "bad.key"));
            cd.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class), any(CorrelationData.class));

        TestDomainEvent eventReturn = new TestDomainEvent(UUID.randomUUID(), Instant.now(), "OrderReturn");
        assertThrows(RuntimeException.class, () -> publisher.publishDomainEvent(eventReturn));
    }

    @Test
    @DisplayName("AMQP Resilience: Skips broker call when rabbitMqEnabled is false without throwing")
    void testSkipsDispatchWhenDisabled() {
        ReflectionTestUtils.setField(publisher, "rabbitMqEnabled", false);

        TestDomainEvent event = new TestDomainEvent(UUID.randomUUID(), Instant.now(), "Order2");

        assertDoesNotThrow(() -> publisher.publishDomainEvent(event));
        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class));
        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class), any(CorrelationData.class));
    }
}

