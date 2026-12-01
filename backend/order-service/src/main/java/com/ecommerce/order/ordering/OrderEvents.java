package com.ecommerce.order.ordering;

import com.ecommerce.platform.messaging.DomainEventPublisher;
import com.ecommerce.platform.messaging.Topics;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** The events order-service publishes. Contracts are documented in docs/events.md. */
@Component
public class OrderEvents {

    public record Item(String sku, int quantity, BigDecimal unitPrice) {
    }

    /** {@code paymentSimulation} is a test control for the mock gateway. */
    public record OrderCreated(UUID orderId, String orderNumber, UUID userId, BigDecimal amount, String currency,
            List<Item> items, String paymentSimulation) {
    }

    public record OrderConfirmed(UUID orderId, String orderNumber, UUID userId, BigDecimal amount, String currency) {
    }

    public record OrderCancelled(UUID orderId, String orderNumber, UUID userId, String reason,
            OrderStatus previousStatus) {
    }

    private final DomainEventPublisher publisher;

    public OrderEvents(DomainEventPublisher publisher) {
        this.publisher = publisher;
    }

    public void created(Order order, String paymentSimulation) {
        publish(order, "OrderCreated", new OrderCreated(order.getId(), order.getOrderNumber(), order.getUserId(),
                order.getTotal(), order.getCurrency(),
                order.getItems().stream()
                        .map(i -> new Item(i.getSku(), i.getQuantity(), i.getUnitPrice()))
                        .toList(),
                paymentSimulation));
    }

    public void confirmed(Order order) {
        publish(order, "OrderConfirmed", new OrderConfirmed(order.getId(), order.getOrderNumber(), order.getUserId(),
                order.getTotal(), order.getCurrency()));
    }

    public void cancelled(Order order, OrderStatus previous) {
        publish(order, "OrderCancelled", new OrderCancelled(order.getId(), order.getOrderNumber(),
                order.getUserId(), order.getCancellationReason(), previous));
    }

    private void publish(Order order, String type, Object payload) {
        publisher.publish(Topics.ORDER_EVENTS, order.getId().toString(), type, payload);
    }
}
