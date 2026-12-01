package com.ecommerce.payment.domain;

import java.util.EnumSet;
import java.util.Set;

public enum PaymentStatus {
    INITIATED,
    PENDING,
    AUTHORIZED,
    CAPTURED,
    FAILED,
    VOIDED,
    PARTIALLY_REFUNDED,
    REFUNDED;

    public Set<PaymentStatus> allowedNext() {
        return switch (this) {
            case INITIATED -> EnumSet.of(PENDING, AUTHORIZED, FAILED, VOIDED);
            case PENDING -> EnumSet.of(AUTHORIZED, FAILED, VOIDED);
            case AUTHORIZED -> EnumSet.of(CAPTURED, VOIDED);
            case CAPTURED, PARTIALLY_REFUNDED -> EnumSet.of(PARTIALLY_REFUNDED, REFUNDED);
            case FAILED, VOIDED, REFUNDED -> EnumSet.noneOf(PaymentStatus.class);
        };
    }

    public boolean canMoveTo(PaymentStatus target) {
        return allowedNext().contains(target);
    }

    /** Still waiting for an authorisation result. */
    public boolean isAwaitingResult() {
        return this == INITIATED || this == PENDING;
    }

    public boolean isRefundable() {
        return this == CAPTURED || this == PARTIALLY_REFUNDED;
    }
}
