package main;

import com.fasterxml.jackson.databind.ObjectMapper;
import contracts.events.EventType;
import contracts.events.OrderType;
import main.application.service.OrderService;
import main.infrastructure.messaging.DeliveryEventConsumer;
import main.infrastructure.persistence.entity.ProcessedEventJpaEntity;
import main.infrastructure.persistence.repository.ProcessedEventJpaRepository;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeliveryEventConsumerTest {

    @Test
    void readyForHandoverEvent_marksOrderAndStoresProcessedEvent() throws Exception {
        ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
        OrderService orderService = mock(OrderService.class);
        ProcessedEventJpaRepository repository = mock(ProcessedEventJpaRepository.class);
        DeliveryEventConsumer consumer = new DeliveryEventConsumer(objectMapper, orderService, repository);

        UUID eventId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        when(repository.existsById(eventId)).thenReturn(false);

        consumer.onMessage("""
                {
                  "eventId": "%s",
                  "eventType": "ORDER_READY_FOR_HANDOVER",
                  "occurredAt": "2026-07-01T12:00:00Z",
                  "traceId": "trace-delivery",
                  "orderId": "%s",
                  "orderType": "STOCK",
                  "payload": {
                    "deliveryTaskId": "%s",
                    "storeId": "%s",
                    "storeCode": "MAIN_SHOWROOM",
                    "plannedHandoverAt": "2026-07-02T10:00:00Z"
                  }
                }
                """.formatted(eventId, orderId, UUID.randomUUID(), UUID.randomUUID()));

        verify(orderService).markOrderReadyForHandover(orderId, OrderType.STOCK);

        var captor = org.mockito.ArgumentCaptor.forClass(ProcessedEventJpaEntity.class);
        verify(repository).save(captor.capture());
        assertEquals(eventId, captor.getValue().getId());
        assertEquals(EventType.ORDER_READY_FOR_HANDOVER.name(), captor.getValue().getEventType());
        assertEquals(orderId, captor.getValue().getOrderId());
        assertEquals("trace-delivery", captor.getValue().getTraceId());
    }

    @Test
    void duplicateDeliveryEvent_isIgnored() throws Exception {
        ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
        OrderService orderService = mock(OrderService.class);
        ProcessedEventJpaRepository repository = mock(ProcessedEventJpaRepository.class);
        DeliveryEventConsumer consumer = new DeliveryEventConsumer(objectMapper, orderService, repository);

        UUID eventId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        when(repository.existsById(eventId)).thenReturn(true);

        consumer.onMessage("""
                {
                  "eventId": "%s",
                  "eventType": "ORDER_READY_FOR_HANDOVER",
                  "occurredAt": "2026-07-01T12:00:00Z",
                  "traceId": "trace-delivery",
                  "orderId": "%s",
                  "orderType": "CUSTOM",
                  "payload": null
                }
                """.formatted(eventId, orderId));

        verify(orderService, never()).markOrderReadyForHandover(orderId, OrderType.CUSTOM);
        verify(repository, never()).save(org.mockito.ArgumentMatchers.any(ProcessedEventJpaEntity.class));
    }
}
