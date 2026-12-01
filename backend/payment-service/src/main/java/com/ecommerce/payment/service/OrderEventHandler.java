package com.ecommerce.payment.service;

import com.ecommerce.payment.domain.Payment;
import com.ecommerce.payment.domain.PaymentStatus;
import com.ecommerce.payment.gateway.PaymentGatewayAdapter;
import com.ecommerce.payment.repository.PaymentLogRepository;
import com.ecommerce.payment.repository.PaymentRepository;
import com.ecommerce.platform.messaging.ProcessedEventStore;
import java.math.BigDecimal;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Saga participant: reacts to order events idempotently. */
@Service
public class OrderEventHandler {

    static final String CONSUMER_GROUP = "payment-service";
    private static final Logger log = LoggerFactory.getLogger(OrderEventHandler.class);

    private final PaymentRepository payments;
    private final PaymentLogRepository paymentLog;
    private final PaymentProcessor processor;
    private final RefundService refunds;
    private final PaymentGatewayAdapter gateway;
    private final ProcessedEventStore processedEvents;
    private final TransactionTemplate transaction;

    public OrderEventHandler(PaymentRepository payments, PaymentLogRepository paymentLog,
            PaymentProcessor processor, RefundService refunds, PaymentGatewayAdapter gateway,
            ProcessedEventStore processedEvents, PlatformTransactionManager transactionManager) {
        this.payments = payments;
        this.paymentLog = paymentLog;
        this.processor = processor;
        this.refunds = refunds;
        this.gateway = gateway;
        this.processedEvents = processedEvents;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    public void onOrderCreated(UUID eventId, UUID orderId, UUID userId, BigDecimal amount, String currency,
            String simulation) {
        if (alreadyProcessed(eventId, "OrderCreated")) {
            return;
        }
        // The unique order_id makes this safe even if the same order arrives under two event ids.
        UUID paymentId = transaction.execute(status -> payments.findByOrderId(orderId)
                .orElseGet(() -> payments.saveAndFlush(
                        Payment.initiate(orderId, userId, amount, currency, simulation)))
                .getId());
        processor.authorize(paymentId, payment -> processedEvents.markProcessed(eventId, CONSUMER_GROUP));
    }

    /** Compensation: whatever was taken for a cancelled order is given back. */
    public void onOrderCancelled(UUID eventId, UUID orderId, UUID userId, BigDecimal amount, String currency) {
        if (alreadyProcessed(eventId, "OrderCancelled")) {
            return;
        }
        Payment existing = transaction.execute(status -> payments.findByOrderId(orderId).orElse(null));
        if (existing == null) {
            // Remember the cancellation so a late or replayed OrderCreated cannot charge.
            transaction.executeWithoutResult(status -> {
                Payment tombstone = Payment.initiate(orderId, userId, amount, currency, "SUCCESS");
                tombstone.voidPayment("ORDER_CANCELLED");
                payments.save(tombstone);
                processedEvents.markProcessed(eventId, CONSUMER_GROUP);
            });
            return;
        }
        if (existing.getStatus() == PaymentStatus.AUTHORIZED) {
            gateway.voidAuthorization(existing.getGatewayReference());
        }
        if (existing.getStatus().isRefundable()) {
            refunds.refundRemaining(existing.getId(), "order-cancelled:" + orderId);
        }
        transaction.executeWithoutResult(status -> {
            Payment payment = payments.lockById(existing.getId()).orElseThrow();
            if (payment.getStatus().canMoveTo(PaymentStatus.VOIDED)) {
                payment.voidPayment("ORDER_CANCELLED");
                paymentLog.recordAttempt(payment.getId(), "VOID", "APPROVED", "Order cancelled");
                log.info("Voided payment {} for cancelled order {}", payment.getId(), orderId);
            }
            processedEvents.markProcessed(eventId, CONSUMER_GROUP);
        });
    }

    private boolean alreadyProcessed(UUID eventId, String type) {
        boolean processed = Boolean.TRUE.equals(
                transaction.execute(status -> processedEvents.isProcessed(eventId, CONSUMER_GROUP)));
        if (processed) {
            log.info("Ignoring duplicate {} event {}", type, eventId);
        }
        return processed;
    }
}
