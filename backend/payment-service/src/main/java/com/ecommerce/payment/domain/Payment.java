package com.ecommerce.payment.domain;

import com.ecommerce.platform.web.ApiException;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "payments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Payment {

    @Id
    private UUID id;
    private UUID orderId;
    private UUID userId;
    private BigDecimal amount;
    private String currency;

    @Enumerated(EnumType.STRING)
    private PaymentStatus status;

    private String simulation;
    private String gatewayReference;
    private String failureReason;
    private BigDecimal refundedAmount;

    @Version
    private Long version;

    private Instant createdAt;
    private Instant updatedAt;

    public static Payment initiate(UUID orderId, UUID userId, BigDecimal amount, String currency,
            String simulation) {
        Payment payment = new Payment();
        payment.id = UUID.randomUUID();
        payment.orderId = orderId;
        payment.userId = userId;
        payment.amount = amount;
        payment.currency = currency;
        payment.simulation = simulation;
        payment.status = PaymentStatus.INITIATED;
        payment.refundedAmount = BigDecimal.ZERO.setScale(2);
        payment.createdAt = Instant.now();
        payment.updatedAt = payment.createdAt;
        return payment;
    }

    public void authorize(String reference) {
        moveTo(PaymentStatus.AUTHORIZED);
        if (reference != null) {
            gatewayReference = reference;
        }
    }

    public void awaitCallback(String reference) {
        moveTo(PaymentStatus.PENDING);
        gatewayReference = reference;
    }

    public void fail(String reference, String reason) {
        moveTo(PaymentStatus.FAILED);
        if (reference != null) {
            gatewayReference = reference;
        }
        failureReason = reason;
    }

    public void capture() {
        moveTo(PaymentStatus.CAPTURED);
    }

    public void voidPayment(String reason) {
        moveTo(PaymentStatus.VOIDED);
        failureReason = reason;
    }

    public void applyRefund(BigDecimal refundAmount) {
        BigDecimal total = refundedAmount.add(refundAmount);
        if (total.compareTo(amount) > 0) {
            throw ApiException.unprocessable("REFUND_EXCEEDS_PAYMENT", "Refunds cannot exceed the payment amount");
        }
        moveTo(total.compareTo(amount) == 0 ? PaymentStatus.REFUNDED : PaymentStatus.PARTIALLY_REFUNDED);
        refundedAmount = total;
    }

    private void moveTo(PaymentStatus target) {
        if (!status.canMoveTo(target)) {
            throw ApiException.conflict("INVALID_PAYMENT_STATE",
                    "A payment cannot move from " + status + " to " + target);
        }
        status = target;
        updatedAt = Instant.now();
    }
}
