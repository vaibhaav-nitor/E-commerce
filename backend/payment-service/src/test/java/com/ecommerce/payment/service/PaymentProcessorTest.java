package com.ecommerce.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ecommerce.payment.config.PaymentServiceProperties;
import com.ecommerce.payment.domain.Payment;
import com.ecommerce.payment.domain.PaymentStatus;
import com.ecommerce.payment.gateway.PaymentGatewayAdapter;
import com.ecommerce.payment.gateway.PaymentGatewayAdapter.GatewayResult;
import com.ecommerce.payment.gateway.PaymentGatewayTimeoutException;
import com.ecommerce.payment.repository.PaymentLogRepository;
import com.ecommerce.payment.repository.PaymentRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

@ExtendWith(MockitoExtension.class)
class PaymentProcessorTest {

    @Mock PaymentRepository payments;
    @Mock PaymentLogRepository paymentLog;
    @Mock PaymentGatewayAdapter gateway;
    @Mock PaymentEvents events;

    private PaymentProcessor processor;
    private Payment payment;

    @BeforeEach
    void setUp() {
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        processor = new PaymentProcessor(payments, paymentLog, gateway, events,
                new PaymentServiceProperties("a-test-secret-of-enough-length", Duration.ofMinutes(5), 3,
                        Duration.ZERO, Duration.ZERO, Duration.ZERO, true),
                transactions);
        payment = Payment.initiate(UUID.randomUUID(), UUID.randomUUID(), BigDecimal.TEN, "USD", "SUCCESS");
        when(payments.findById(payment.getId())).thenReturn(Optional.of(payment));
    }

    @Test
    void recoversWhenARetrySucceeds() {
        when(payments.lockById(payment.getId())).thenReturn(Optional.of(payment));
        when(gateway.authorize(any()))
                .thenThrow(new PaymentGatewayTimeoutException("slow"))
                .thenReturn(new GatewayResult(PaymentGatewayAdapter.Status.APPROVED, "ref", null));

        processor.authorize(payment.getId(), p -> { });

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.AUTHORIZED);
        verify(gateway, times(2)).authorize(any());
        verify(events).authorized(payment);
    }

    @Test
    void failsAfterTheLastTimeoutAndRecordsEveryAttempt() {
        when(payments.lockById(payment.getId())).thenReturn(Optional.of(payment));
        when(gateway.authorize(any())).thenThrow(new PaymentGatewayTimeoutException("slow"));

        processor.authorize(payment.getId(), p -> { });

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(payment.getFailureReason()).isEqualTo("GATEWAY_TIMEOUT");
        verify(gateway, times(3)).authorize(any());
        verify(paymentLog, times(3)).recordAttempt(eq(payment.getId()), eq("AUTHORIZE"), eq("TIMEOUT"),
                anyString());
        verify(events).failed(payment);
    }

    @Test
    void neverChargesAResolvedPaymentAgain() {
        payment.authorize("ref");

        processor.authorize(payment.getId(), p -> { });

        verify(gateway, never()).authorize(any());
        verify(events, never()).authorized(any());
    }
}
