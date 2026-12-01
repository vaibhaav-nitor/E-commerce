package com.ecommerce.payment.gateway;

import com.ecommerce.payment.config.PaymentServiceProperties;
import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.stereotype.Component;

/** The only gateway in this platform. No real money or payment data is ever involved. */
@Component
public class MockPaymentGatewayAdapter implements PaymentGatewayAdapter {

    private final MockCallbackDispatcher callbacks;
    private final Duration timeoutDelay;

    public MockPaymentGatewayAdapter(MockCallbackDispatcher callbacks, PaymentServiceProperties properties) {
        this.callbacks = callbacks;
        this.timeoutDelay = properties.mockTimeoutDelay();
    }

    @Override
    public GatewayResult authorize(AuthorizationRequest request) {
        // Derived from the payment id, so a retry returns the same reference.
        String reference = "mock_" + request.paymentId().toString().replace("-", "");
        return switch (PaymentSimulation.valueOf(request.testDirective())) {
            case SUCCESS -> new GatewayResult(Status.APPROVED, reference, null);
            case FAILURE -> new GatewayResult(Status.DECLINED, reference, "PAYMENT_DECLINED");
            case TIMEOUT -> throw timeout();
            case PENDING -> new GatewayResult(Status.PENDING, reference, null);
            case DUPLICATE_CALLBACK -> {
                callbacks.scheduleAuthorizedCallback(request.paymentId(), 2);
                yield new GatewayResult(Status.PENDING, reference, null);
            }
        };
    }

    @Override
    public GatewayResult capture(String paymentReference, BigDecimal amount) {
        return new GatewayResult(Status.APPROVED, paymentReference, null);
    }

    @Override
    public GatewayResult voidAuthorization(String paymentReference) {
        return new GatewayResult(Status.APPROVED, paymentReference, null);
    }

    @Override
    public GatewayResult refund(RefundRequest request) {
        String reference = "mock_re_" + request.refundId().toString().replace("-", "");
        return RefundSimulation.valueOf(request.testDirective()) == RefundSimulation.SUCCESS
                ? new GatewayResult(Status.APPROVED, reference, null)
                : new GatewayResult(Status.DECLINED, reference, "REFUND_DECLINED");
    }

    private PaymentGatewayTimeoutException timeout() {
        try {
            Thread.sleep(timeoutDelay);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        return new PaymentGatewayTimeoutException("Mock gateway did not respond within " + timeoutDelay);
    }
}
