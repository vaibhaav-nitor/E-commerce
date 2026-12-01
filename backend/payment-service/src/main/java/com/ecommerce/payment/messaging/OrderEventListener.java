package com.ecommerce.payment.messaging;

import com.ecommerce.payment.gateway.PaymentSimulation;
import com.ecommerce.payment.service.OrderEventHandler;
import com.ecommerce.platform.messaging.EventCodec;
import com.ecommerce.platform.messaging.EventEnvelope;
import com.ecommerce.platform.messaging.InvalidEventException;
import com.ecommerce.platform.messaging.Topics;
import com.ecommerce.platform.web.CorrelationContext;
import java.math.BigDecimal;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
class OrderEventListener {

    private static final Logger log = LoggerFactory.getLogger(OrderEventListener.class);

    record OrderPayload(UUID orderId, UUID userId, BigDecimal amount, String currency, String paymentSimulation) {
    }

    private final EventCodec codec;
    private final OrderEventHandler handler;

    OrderEventListener(EventCodec codec, OrderEventHandler handler) {
        this.codec = codec;
        this.handler = handler;
    }

    @KafkaListener(topics = Topics.ORDER_EVENTS, groupId = "payment-service",
            concurrency = "${platform.kafka.partitions:3}")
    void onOrderEvent(String message) {
        EventEnvelope event = codec.decode(message);
        CorrelationContext.runWith(event.correlationId(), () -> dispatch(event));
    }

    private void dispatch(EventEnvelope event) {
        switch (event.eventType()) {
            case "OrderCreated" -> {
                OrderPayload order = payload(event);
                handler.onOrderCreated(event.eventId(), order.orderId(), order.userId(), order.amount(),
                        order.currency(), simulation(order.paymentSimulation()));
            }
            case "OrderCancelled" -> {
                OrderPayload order = payload(event);
                handler.onOrderCancelled(event.eventId(), order.orderId(), order.userId(), order.amount(),
                        order.currency());
            }
            default -> log.debug("No payment action for {}", event.eventType());
        }
    }

    private OrderPayload payload(EventEnvelope event) {
        OrderPayload order = codec.payload(event, OrderPayload.class);
        if (order.orderId() == null || order.userId() == null || order.currency() == null
                || order.amount() == null || order.amount().signum() <= 0) {
            throw new InvalidEventException(event.eventType() + " is missing required order fields");
        }
        return order;
    }

    private static String simulation(String requested) {
        if (requested == null) {
            return PaymentSimulation.SUCCESS.name();
        }
        try {
            return PaymentSimulation.valueOf(requested).name();
        } catch (IllegalArgumentException unknown) {
            throw new InvalidEventException("Unknown payment simulation " + requested);
        }
    }
}
