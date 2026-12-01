package com.ecommerce.payment.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.ecommerce.payment.config.PaymentServiceProperties;
import com.ecommerce.payment.gateway.PaymentGatewayAdapter.AuthorizationRequest;
import com.ecommerce.payment.gateway.PaymentGatewayAdapter.RefundRequest;
import com.ecommerce.payment.gateway.PaymentGatewayAdapter.Status;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MockPaymentGatewayAdapterTest {

    private final MockCallbackDispatcher callbacks = mock(MockCallbackDispatcher.class);
    private final MockPaymentGatewayAdapter gateway = new MockPaymentGatewayAdapter(callbacks,
            new PaymentServiceProperties("a-test-secret-of-enough-length", Duration.ofMinutes(5), 3,
                    Duration.ZERO, Duration.ZERO, Duration.ZERO, true));

    @ParameterizedTest
    @CsvSource({"SUCCESS, APPROVED", "FAILURE, DECLINED", "PENDING, PENDING"})
    void simulatesImmediateOutcomes(String directive, Status expected) {
        assertThat(gateway.authorize(request(UUID.randomUUID(), directive)).status()).isEqualTo(expected);
        verify(callbacks, never()).scheduleAuthorizedCallback(any(), anyInt());
    }

    @Test
    void simulatesATimeout() {
        assertThatThrownBy(() -> gateway.authorize(request(UUID.randomUUID(), "TIMEOUT")))
                .isInstanceOf(PaymentGatewayTimeoutException.class);
    }

    @Test
    void duplicateCallbackSimulationSchedulesTwoDeliveries() {
        UUID paymentId = UUID.randomUUID();

        assertThat(gateway.authorize(request(paymentId, "DUPLICATE_CALLBACK")).status()).isEqualTo(Status.PENDING);

        verify(callbacks).scheduleAuthorizedCallback(paymentId, 2);
    }

    @Test
    void isIdempotentByPaymentId() {
        UUID paymentId = UUID.randomUUID();

        assertThat(gateway.authorize(request(paymentId, "SUCCESS")).reference())
                .isEqualTo(gateway.authorize(request(paymentId, "SUCCESS")).reference());
    }

    @ParameterizedTest
    @CsvSource({"SUCCESS, APPROVED", "FAILURE, DECLINED"})
    void simulatesRefundOutcomes(String directive, Status expected) {
        assertThat(gateway.refund(new RefundRequest(UUID.randomUUID(), "ref", BigDecimal.ONE, directive)).status())
                .isEqualTo(expected);
    }

    private static AuthorizationRequest request(UUID paymentId, String directive) {
        return new AuthorizationRequest(paymentId, UUID.randomUUID(), BigDecimal.TEN, "USD", directive);
    }
}
