package com.ecommerce.order.ordering;

import java.util.EnumSet;
import java.util.Set;

/** The order state machine. Refunds are a payment concern and deliberately not a status. */
public enum OrderStatus {
    CREATED,
    PENDING_PAYMENT,
    CONFIRMED,
    PROCESSING,
    SHIPPED,
    DELIVERED,
    CANCELLED;

    public Set<OrderStatus> allowedNext() {
        return switch (this) {
            case CREATED -> EnumSet.of(PENDING_PAYMENT, CANCELLED);
            case PENDING_PAYMENT -> EnumSet.of(CONFIRMED, CANCELLED);
            case CONFIRMED -> EnumSet.of(PROCESSING, CANCELLED);
            case PROCESSING -> EnumSet.of(SHIPPED, CANCELLED);
            case SHIPPED -> EnumSet.of(DELIVERED);
            case DELIVERED, CANCELLED -> EnumSet.noneOf(OrderStatus.class);
        };
    }

    public boolean canMoveTo(OrderStatus target) {
        return allowedNext().contains(target);
    }

    public boolean customerMayCancel() {
        return this == PENDING_PAYMENT || this == CONFIRMED;
    }
}
