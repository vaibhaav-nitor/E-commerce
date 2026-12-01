package com.ecommerce.payment.gateway;

/** The provider did not answer in time; the outcome is unknown. */
public class PaymentGatewayTimeoutException extends RuntimeException {

    public PaymentGatewayTimeoutException(String message) {
        super(message);
    }
}
