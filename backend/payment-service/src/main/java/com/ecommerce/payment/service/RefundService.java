package com.ecommerce.payment.service;

import com.ecommerce.payment.domain.Payment;
import com.ecommerce.payment.domain.Refund;
import com.ecommerce.payment.gateway.PaymentGatewayAdapter;
import com.ecommerce.payment.gateway.PaymentGatewayAdapter.GatewayResult;
import com.ecommerce.payment.gateway.PaymentGatewayAdapter.RefundRequest;
import com.ecommerce.payment.gateway.PaymentGatewayAdapter.Status;
import com.ecommerce.payment.gateway.PaymentGatewayTimeoutException;
import com.ecommerce.payment.gateway.RefundSimulation;
import com.ecommerce.payment.repository.PaymentLogRepository;
import com.ecommerce.payment.repository.PaymentRepository;
import com.ecommerce.payment.repository.RefundRepository;
import com.ecommerce.platform.idempotency.IdempotencyStore;
import com.ecommerce.platform.web.ApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class RefundService {

    private static final String SCOPE = "refund";

    public record Result(Refund refund, boolean replayed) {
    }

    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final PaymentLogRepository paymentLog;
    private final PaymentGatewayAdapter gateway;
    private final PaymentEvents events;
    private final IdempotencyStore idempotency;
    private final TransactionTemplate transaction;

    public RefundService(PaymentRepository payments, RefundRepository refunds, PaymentLogRepository paymentLog,
            PaymentGatewayAdapter gateway, PaymentEvents events, IdempotencyStore idempotency,
            PlatformTransactionManager transactionManager) {
        this.payments = payments;
        this.refunds = refunds;
        this.paymentLog = paymentLog;
        this.gateway = gateway;
        this.events = events;
        this.idempotency = idempotency;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    public List<Refund> list(UUID paymentId) {
        return refunds.findByPaymentIdOrderByCreatedAtAsc(paymentId);
    }

    /**
     * Reserves the amount, calls the gateway outside any transaction, then settles. A repeat with
     * the same key returns the same refund, finishing it first if a crash left it pending.
     */
    public Result refund(UUID paymentId, String idempotencyKey, BigDecimal requested, String reason,
            RefundSimulation simulation) {
        BigDecimal amount = requested.setScale(2, RoundingMode.UNNECESSARY);
        IdempotencyStore.Claim claim = idempotency.claim(SCOPE, paymentId, idempotencyKey,
                IdempotencyStore.hash(amount.toPlainString() + "|" + reason + "|" + simulation));
        if (claim.isReplay()) {
            Refund existing = transaction.execute(s -> require(claim.resourceId()));
            return new Result(existing.getStatus() == Refund.Status.PENDING ? settle(existing.getId()) : existing,
                    true);
        }
        Refund refund;
        try {
            refund = transaction.execute(status -> {
                Payment payment = payments.lockById(paymentId)
                        .orElseThrow(() -> ApiException.notFound("Payment"));
                if (!payment.getStatus().isRefundable()) {
                    throw ApiException.conflict("PAYMENT_NOT_REFUNDABLE",
                            "Only captured payments can be refunded; this one is " + payment.getStatus());
                }
                if (refunds.committedAmount(paymentId).add(amount).compareTo(payment.getAmount()) > 0) {
                    throw ApiException.unprocessable("REFUND_EXCEEDS_PAYMENT",
                            "Refunds cannot exceed the payment amount");
                }
                Refund created = refunds.save(Refund.request(paymentId, amount, reason, simulation.name()));
                idempotency.complete(claim, created.getId());
                return created;
            });
        } catch (RuntimeException ex) {
            idempotency.release(claim);
            throw ex;
        }
        return new Result(settle(refund.getId()), false);
    }

    /** Refunds whatever remains after an order was cancelled. Safe to call repeatedly. */
    public void refundRemaining(UUID paymentId, String cancellationKey) {
        BigDecimal remaining = transaction.execute(status -> {
            Payment payment = payments.findById(paymentId).orElseThrow(() -> ApiException.notFound("Payment"));
            return payment.getAmount().subtract(refunds.committedAmount(paymentId));
        });
        // A pending refund from an interrupted earlier delivery is finished rather than repeated.
        list(paymentId).stream()
                .filter(r -> r.getStatus() == Refund.Status.PENDING)
                .forEach(r -> settle(r.getId()));
        if (remaining.signum() > 0) {
            refund(paymentId, cancellationKey, remaining, "ORDER_CANCELLED", RefundSimulation.SUCCESS);
        }
    }

    private Refund settle(UUID refundId) {
        Refund pending = transaction.execute(status -> require(refundId));
        String reference = transaction.execute(status -> payments.findById(pending.getPaymentId())
                .map(Payment::getGatewayReference).orElse(null));
        GatewayResult result;
        try {
            result = gateway.refund(new RefundRequest(pending.getId(), reference, pending.getAmount(),
                    pending.getSimulation()));
        } catch (PaymentGatewayTimeoutException timeout) {
            result = new GatewayResult(Status.DECLINED, null, "GATEWAY_TIMEOUT");
        }
        GatewayResult outcome = result;
        return transaction.execute(status -> {
            Payment payment = payments.lockById(pending.getPaymentId())
                    .orElseThrow(() -> ApiException.notFound("Payment"));
            Refund refund = require(refundId);
            if (refund.getStatus() != Refund.Status.PENDING) {
                return refund;
            }
            if (outcome.status() == Status.APPROVED) {
                refund.complete(outcome.reference());
                payment.applyRefund(refund.getAmount());
                events.refundCompleted(payment, refund);
            } else {
                refund.fail(outcome.reference(), outcome.reason());
                events.refundFailed();
            }
            paymentLog.recordAttempt(payment.getId(), "REFUND", outcome.status().name(), outcome.reason());
            return refund;
        });
    }

    private Refund require(UUID id) {
        return refunds.findById(id).orElseThrow(() -> ApiException.notFound("Refund"));
    }
}
