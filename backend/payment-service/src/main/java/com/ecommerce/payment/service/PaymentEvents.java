package com.ecommerce.payment.service;

import com.ecommerce.payment.domain.Payment;
import com.ecommerce.payment.domain.Refund;
import com.ecommerce.platform.messaging.DomainEventPublisher;
import com.ecommerce.platform.messaging.Topics;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Publishes payment events and counts outcomes. Contracts are in docs/events.md. */
@Component
public class PaymentEvents {

    public record PaymentAuthorized(UUID paymentId, UUID orderId, UUID userId, BigDecimal amount, String currency,
            String gatewayReference) {
    }

    public record PaymentFailed(UUID paymentId, UUID orderId, UUID userId, BigDecimal amount, String currency,
            String reason) {
    }

    public record RefundCompleted(UUID refundId, UUID paymentId, UUID orderId, BigDecimal amount, String currency) {
    }

    private final DomainEventPublisher publisher;
    private final MeterRegistry meters;

    public PaymentEvents(DomainEventPublisher publisher, MeterRegistry meters) {
        this.publisher = publisher;
        this.meters = meters;
    }

    public void authorized(Payment p) {
        publish(p, "PaymentAuthorized", new PaymentAuthorized(p.getId(), p.getOrderId(), p.getUserId(),
                p.getAmount(), p.getCurrency(), p.getGatewayReference()));
        countAfterCommit("payments.processed", "success");
    }

    public void failed(Payment p) {
        publish(p, "PaymentFailed", new PaymentFailed(p.getId(), p.getOrderId(), p.getUserId(), p.getAmount(),
                p.getCurrency(), p.getFailureReason()));
        countAfterCommit("payments.processed", "failure");
    }

    public void refundCompleted(Payment p, Refund refund) {
        publish(p, "RefundCompleted", new RefundCompleted(refund.getId(), p.getId(), p.getOrderId(),
                refund.getAmount(), p.getCurrency()));
        countAfterCommit("payments.refunds", "success");
    }

    public void refundFailed() {
        countAfterCommit("payments.refunds", "failure");
    }

    private void publish(Payment payment, String type, Object payload) {
        publisher.publish(Topics.PAYMENT_EVENTS, payment.getOrderId().toString(), type, payload);
    }

    /** A rolled-back transaction must not be counted. */
    private void countAfterCommit(String metric, String outcome) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                meters.counter(metric, "outcome", outcome).increment();
            }
        });
    }
}
