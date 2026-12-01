package com.ecommerce.payment.service;

import com.ecommerce.payment.config.PaymentServiceProperties;
import com.ecommerce.payment.domain.Payment;
import com.ecommerce.payment.domain.PaymentStatus;
import com.ecommerce.payment.gateway.PaymentGatewayAdapter;
import com.ecommerce.payment.gateway.PaymentSimulation;
import com.ecommerce.payment.repository.PaymentLogRepository;
import com.ecommerce.payment.repository.PaymentRepository;
import com.ecommerce.platform.idempotency.IdempotencyStore;
import com.ecommerce.platform.security.CurrentUser;
import com.ecommerce.platform.web.ApiException;
import com.ecommerce.platform.web.PageResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Use cases behind the REST API. */
@Service
public class PaymentService {

    private static final String SCOPE = "payment";

    public record InitiateCommand(UUID orderId, UUID userId, BigDecimal amount, String currency,
            PaymentSimulation simulation) {
    }

    public record Result(Payment payment, boolean replayed) {
    }

    private final PaymentRepository payments;
    private final PaymentLogRepository paymentLog;
    private final PaymentProcessor processor;
    private final PaymentGatewayAdapter gateway;
    private final IdempotencyStore idempotency;
    private final PaymentServiceProperties properties;
    private final TransactionTemplate transaction;

    public PaymentService(PaymentRepository payments, PaymentLogRepository paymentLog, PaymentProcessor processor,
            PaymentGatewayAdapter gateway, IdempotencyStore idempotency, PaymentServiceProperties properties,
            PlatformTransactionManager transactionManager) {
        this.payments = payments;
        this.paymentLog = paymentLog;
        this.processor = processor;
        this.gateway = gateway;
        this.idempotency = idempotency;
        this.properties = properties;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** Manual initiation for testing. The normal path is the OrderCreated event. */
    public Result initiate(CurrentUser caller, String idempotencyKey, InitiateCommand command) {
        if (command.simulation() != PaymentSimulation.SUCCESS) {
            requireSimulationEnabled();
        }
        BigDecimal amount = command.amount().setScale(2, RoundingMode.UNNECESSARY);
        IdempotencyStore.Claim claim = idempotency.claim(SCOPE, caller.id(), idempotencyKey,
                IdempotencyStore.hash(command.orderId() + "|" + command.userId() + "|" + amount.toPlainString()
                        + "|" + command.currency() + "|" + command.simulation()));
        if (claim.isReplay()) {
            return new Result(processor.authorize(claim.resourceId(), p -> { }), true);
        }
        UUID paymentId;
        try {
            paymentId = transaction.execute(status -> {
                if (payments.findByOrderId(command.orderId()).isPresent()) {
                    throw ApiException.conflict("DUPLICATE_PAYMENT", "This order already has a payment");
                }
                Payment payment = payments.saveAndFlush(Payment.initiate(command.orderId(), command.userId(),
                        amount, command.currency(), command.simulation().name()));
                idempotency.complete(claim, payment.getId());
                return payment.getId();
            });
        } catch (RuntimeException ex) {
            idempotency.release(claim);
            throw ex;
        }
        return new Result(processor.authorize(paymentId, p -> { }), false);
    }

    public Payment get(UUID id, CurrentUser caller) {
        Payment payment = require(id);
        caller.requireOwnerOrAdmin(payment.getUserId(), "Payment");
        return payment;
    }

    public PageResponse<Payment> search(UUID userId, UUID orderId, PaymentStatus status, Pageable pageable) {
        return PageResponse.from(payments.search(userId, orderId, status, pageable), payment -> payment);
    }

    public List<PaymentLogRepository.Attempt> attempts(UUID paymentId) {
        require(paymentId);
        return paymentLog.attempts(paymentId);
    }

    /** Idempotent: capturing a captured payment returns it unchanged. */
    public Payment capture(UUID id) {
        Payment payment = require(id);
        if (payment.getStatus() == PaymentStatus.CAPTURED) {
            return payment;
        }
        if (payment.getStatus() != PaymentStatus.AUTHORIZED) {
            throw ApiException.conflict("INVALID_PAYMENT_STATE",
                    "Only authorised payments can be captured; this one is " + payment.getStatus());
        }
        gateway.capture(payment.getGatewayReference(), payment.getAmount());
        return transaction.execute(status -> {
            Payment locked = payments.lockById(id).orElseThrow(() -> ApiException.notFound("Payment"));
            if (locked.getStatus() != PaymentStatus.CAPTURED) {
                locked.capture();
                paymentLog.recordAttempt(id, "CAPTURE", "APPROVED", null);
            }
            return locked;
        });
    }

    public void requireSimulationEnabled() {
        if (!properties.simulationEnabled()) {
            throw ApiException.unprocessable("SIMULATION_DISABLED", "Payment simulation is disabled");
        }
    }

    private Payment require(UUID id) {
        return payments.findById(id).orElseThrow(() -> ApiException.notFound("Payment"));
    }
}
