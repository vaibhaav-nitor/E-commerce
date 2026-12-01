package com.ecommerce.payment.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Persistable;

@Entity
@Table(name = "refunds")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Refund implements Persistable<UUID> {

    public enum Status {
        PENDING,
        COMPLETED,
        FAILED
    }

    @Id
    private UUID id;
    private UUID paymentId;
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    private Status status;

    private String reason;
    private String simulation;
    private String gatewayReference;
    private String failureReason;
    private Instant createdAt;
    private Instant updatedAt;

    @jakarta.persistence.Transient
    private boolean isNew;

    public static Refund request(UUID paymentId, BigDecimal amount, String reason, String simulation) {
        Refund refund = new Refund();
        refund.id = UUID.randomUUID();
        refund.paymentId = paymentId;
        refund.amount = amount;
        refund.reason = reason;
        refund.simulation = simulation;
        refund.status = Status.PENDING;
        refund.createdAt = Instant.now();
        refund.updatedAt = refund.createdAt;
        refund.isNew = true;
        return refund;
    }

    public void complete(String reference) {
        status = Status.COMPLETED;
        gatewayReference = reference;
        updatedAt = Instant.now();
    }

    public void fail(String reference, String why) {
        status = Status.FAILED;
        gatewayReference = reference;
        failureReason = why;
        updatedAt = Instant.now();
    }

    @Override
    public boolean isNew() {
        return isNew;
    }
}
