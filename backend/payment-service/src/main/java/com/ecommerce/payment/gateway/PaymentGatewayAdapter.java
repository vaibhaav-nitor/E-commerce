package com.ecommerce.payment.gateway;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * The boundary to a payment provider. A real provider can be added by implementing this interface;
 * the payment business logic does not change.
 *
 * <p>Every operation must be idempotent for the same reference, because the service retries after
 * timeouts and restarts. {@code testDirective} is meaningful only to the mock; real adapters
 * ignore it. Card or bank data never passes through this interface.
 */
public interface PaymentGatewayAdapter {

    enum Status {
        APPROVED,
        DECLINED,
        PENDING
    }

    record AuthorizationRequest(UUID paymentId, UUID orderId, BigDecimal amount, String currency,
            String testDirective) {
    }

    record RefundRequest(UUID refundId, String paymentReference, BigDecimal amount, String testDirective) {
    }

    record GatewayResult(Status status, String reference, String reason) {
    }

    GatewayResult authorize(AuthorizationRequest request);

    GatewayResult capture(String paymentReference, BigDecimal amount);

    GatewayResult voidAuthorization(String paymentReference);

    GatewayResult refund(RefundRequest request);
}
