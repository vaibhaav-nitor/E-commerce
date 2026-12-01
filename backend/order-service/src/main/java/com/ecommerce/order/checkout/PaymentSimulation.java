package com.ecommerce.order.checkout;

/** Outcomes the mock payment gateway can be asked to produce. */
public enum PaymentSimulation {
    SUCCESS,
    FAILURE,
    TIMEOUT,
    PENDING,
    DUPLICATE_CALLBACK
}
