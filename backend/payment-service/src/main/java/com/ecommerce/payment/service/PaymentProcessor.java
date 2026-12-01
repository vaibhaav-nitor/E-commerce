package com.ecommerce.payment.service;

import com.ecommerce.payment.config.PaymentServiceProperties;
import com.ecommerce.payment.domain.Payment;
import com.ecommerce.payment.domain.PaymentStatus;
import com.ecommerce.payment.gateway.PaymentGatewayAdapter;
import com.ecommerce.payment.gateway.PaymentGatewayAdapter.AuthorizationRequest;
import com.ecommerce.payment.gateway.PaymentGatewayAdapter.GatewayResult;
import com.ecommerce.payment.gateway.PaymentGatewayTimeoutException;
import com.ecommerce.payment.repository.PaymentLogRepository;
import com.ecommerce.payment.repository.PaymentRepository;
import com.ecommerce.platform.web.ApiException;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Authorisation in three steps: persist the intent, call the gateway with no transaction open,
 * then record the result and its event atomically. A crash between the steps leaves the payment
 * {@code INITIATED}, and redelivery of the command resumes it.
 */
@Service
public class PaymentProcessor {

    private static final Logger log = LoggerFactory.getLogger(PaymentProcessor.class);

    private final PaymentRepository payments;
    private final PaymentLogRepository paymentLog;
    private final PaymentGatewayAdapter gateway;
    private final PaymentEvents events;
    private final PaymentServiceProperties properties;
    private final TransactionTemplate transaction;

    public PaymentProcessor(PaymentRepository payments, PaymentLogRepository paymentLog,
            PaymentGatewayAdapter gateway, PaymentEvents events, PaymentServiceProperties properties,
            PlatformTransactionManager transactionManager) {
        this.payments = payments;
        this.paymentLog = paymentLog;
        this.gateway = gateway;
        this.events = events;
        this.properties = properties;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * Authorises a payment that is still {@code INITIATED}; otherwise does nothing.
     *
     * @param onRecorded runs in the same transaction as the result, e.g. to mark an event handled
     */
    public Payment authorize(UUID paymentId, Consumer<Payment> onRecorded) {
        Payment payment = transaction.execute(status -> require(paymentId));
        if (payment.getStatus() != PaymentStatus.INITIATED) {
            return transaction.execute(status -> {
                Payment current = require(paymentId);
                onRecorded.accept(current);
                return current;
            });
        }
        GatewayResult result = callGatewayWithRetry(payment);
        return transaction.execute(status -> {
            Payment locked = payments.lockById(paymentId).orElseThrow(() -> ApiException.notFound("Payment"));
            // A webhook may have resolved the payment while the call was in flight.
            if (locked.getStatus() == PaymentStatus.INITIATED) {
                apply(locked, result);
            }
            onRecorded.accept(locked);
            return locked;
        });
    }

    private void apply(Payment payment, GatewayResult result) {
        if (result == null) {
            payment.fail(null, "GATEWAY_TIMEOUT");
            events.failed(payment);
            return;
        }
        switch (result.status()) {
            case APPROVED -> {
                payment.authorize(result.reference());
                events.authorized(payment);
            }
            case DECLINED -> {
                payment.fail(result.reference(), result.reason());
                events.failed(payment);
            }
            case PENDING -> payment.awaitCallback(result.reference());
        }
    }

    /** Returns {@code null} if every attempt timed out. Safe to retry: the adapter is idempotent. */
    private GatewayResult callGatewayWithRetry(Payment payment) {
        AuthorizationRequest request = new AuthorizationRequest(payment.getId(), payment.getOrderId(),
                payment.getAmount(), payment.getCurrency(), payment.getSimulation());
        for (int attempt = 1; attempt <= properties.gatewayMaxAttempts(); attempt++) {
            try {
                GatewayResult result = gateway.authorize(request);
                record(payment.getId(), result.status().name(), result.reason());
                return result;
            } catch (PaymentGatewayTimeoutException timeout) {
                log.warn("Gateway timeout for payment {} (attempt {}/{})", payment.getId(), attempt,
                        properties.gatewayMaxAttempts());
                record(payment.getId(), "TIMEOUT", timeout.getMessage());
                if (attempt < properties.gatewayMaxAttempts()) {
                    backOff(attempt);
                }
            }
        }
        return null;
    }

    private void record(UUID paymentId, String outcome, String detail) {
        transaction.executeWithoutResult(status -> {
            payments.lockById(paymentId);
            paymentLog.recordAttempt(paymentId, "AUTHORIZE", outcome, detail);
        });
    }

    private void backOff(int attempt) {
        try {
            Thread.sleep(properties.gatewayRetryDelay().multipliedBy(attempt));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while retrying the payment gateway", interrupted);
        }
    }

    private Payment require(UUID paymentId) {
        return payments.findById(paymentId).orElseThrow(() -> ApiException.notFound("Payment"));
    }
}
