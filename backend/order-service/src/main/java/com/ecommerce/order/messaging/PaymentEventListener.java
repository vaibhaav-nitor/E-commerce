package com.ecommerce.order.messaging;

import com.ecommerce.order.ordering.OrderSaga;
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
class PaymentEventListener {

    private static final Logger log = LoggerFactory.getLogger(PaymentEventListener.class);

    /** The fields this consumer needs; others are ignored. */
    record PaymentResult(UUID paymentId, UUID orderId, BigDecimal amount, String reason) {
    }

    private final EventCodec codec;
    private final OrderSaga saga;

    PaymentEventListener(EventCodec codec, OrderSaga saga) {
        this.codec = codec;
        this.saga = saga;
    }

    @KafkaListener(topics = Topics.PAYMENT_EVENTS, groupId = "order-service",
            concurrency = "${platform.kafka.partitions:3}")
    void onPaymentEvent(String message) {
        EventEnvelope event = codec.decode(message);
        CorrelationContext.runWith(event.correlationId(), () -> dispatch(event));
    }

    private void dispatch(EventEnvelope event) {
        switch (event.eventType()) {
            case "PaymentAuthorized" -> {
                PaymentResult result = result(event);
                saga.onPaymentAuthorized(event.eventId(), result.orderId(), result.paymentId(), result.amount());
            }
            case "PaymentFailed" -> {
                PaymentResult result = result(event);
                saga.onPaymentFailed(event.eventId(), result.orderId(), result.paymentId(), result.reason());
            }
            // Refunds are a payment concern; they do not change the order.
            default -> log.debug("No order action for {}", event.eventType());
        }
    }

    private PaymentResult result(EventEnvelope event) {
        PaymentResult result = codec.payload(event, PaymentResult.class);
        if (result.orderId() == null || result.paymentId() == null) {
            throw new InvalidEventException(event.eventType() + " is missing orderId or paymentId");
        }
        return result;
    }
}
