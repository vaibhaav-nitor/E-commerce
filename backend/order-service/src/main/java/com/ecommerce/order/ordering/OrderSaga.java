package com.ecommerce.order.ordering;

import com.ecommerce.order.inventory.InventoryService;
import com.ecommerce.platform.messaging.InvalidEventException;
import com.ecommerce.platform.messaging.ProcessedEventStore;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The orchestrator's reactions to payment outcomes. Each handler is idempotent twice over: the
 * processed-event record stops redelivery, and the state machine ignores outcomes that no longer
 * apply (for example an authorisation that arrives after the order was cancelled; payment-service
 * voids that payment when it sees OrderCancelled).
 */
@Service
public class OrderSaga {

    static final String CONSUMER_GROUP = "order-service";
    private static final String ACTOR = "payment-service";
    private static final Logger log = LoggerFactory.getLogger(OrderSaga.class);

    private final OrderRepository orders;
    private final OrderService orderService;
    private final InventoryService inventory;
    private final OrderEvents events;
    private final ProcessedEventStore processedEvents;

    public OrderSaga(OrderRepository orders, OrderService orderService, InventoryService inventory,
            OrderEvents events, ProcessedEventStore processedEvents) {
        this.orders = orders;
        this.orderService = orderService;
        this.inventory = inventory;
        this.events = events;
        this.processedEvents = processedEvents;
    }

    @Transactional
    public void onPaymentAuthorized(UUID eventId, UUID orderId, UUID paymentId, BigDecimal amount) {
        awaitingPayment(eventId, orderId, "PaymentAuthorized").ifPresent(order -> {
            if (amount == null || order.getTotal().compareTo(amount) != 0) {
                throw new InvalidEventException("Authorised amount does not match the total of order " + orderId);
            }
            order.attachPayment(paymentId);
            inventory.commit(orderId);
            order.transitionTo(OrderStatus.CONFIRMED, "Payment authorised", ACTOR);
            events.confirmed(order);
            log.info("Order {} confirmed", orderId);
        });
    }

    @Transactional
    public void onPaymentFailed(UUID eventId, UUID orderId, UUID paymentId, String reason) {
        awaitingPayment(eventId, orderId, "PaymentFailed").ifPresent(order -> {
            order.attachPayment(paymentId);
            orderService.cancelLocked(order, reason == null ? "PAYMENT_FAILED" : reason, ACTOR);
            log.info("Order {} cancelled after failed payment; stock released", orderId);
        });
    }

    /** Cancels an order whose payment never resolved. */
    @Transactional
    public boolean expire(UUID orderId) {
        Order order = orders.lockById(orderId).orElse(null);
        if (order == null || order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            return false;
        }
        orderService.cancelLocked(order, "PAYMENT_TIMEOUT", "order-service");
        log.info("Order {} expired without a payment result; stock released", orderId);
        return true;
    }

    private Optional<Order> awaitingPayment(UUID eventId, UUID orderId, String eventType) {
        if (!processedEvents.markProcessed(eventId, CONSUMER_GROUP)) {
            log.info("Ignoring duplicate {} event {}", eventType, eventId);
            return Optional.empty();
        }
        Optional<Order> order = orders.lockById(orderId);
        if (order.isEmpty()) {
            log.warn("Ignoring {} for unknown order {}", eventType, orderId);
            return Optional.empty();
        }
        if (order.get().getStatus() != OrderStatus.PENDING_PAYMENT) {
            log.info("Ignoring {} for order {} in status {}", eventType, orderId, order.get().getStatus());
            return Optional.empty();
        }
        return order;
    }
}
