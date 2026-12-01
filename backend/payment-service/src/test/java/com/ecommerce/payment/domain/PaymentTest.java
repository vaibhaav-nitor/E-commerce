package com.ecommerce.payment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ecommerce.platform.web.ApiException;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PaymentTest {

    @Test
    void followsAuthoriseCaptureRefund() {
        Payment payment = payment();
        payment.authorize("ref");
        payment.capture();
        payment.applyRefund(new BigDecimal("40.00"));
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PARTIALLY_REFUNDED);
        payment.applyRefund(new BigDecimal("60.00"));
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
    }

    @Test
    void cannotRefundMoreThanWasPaid() {
        Payment payment = payment();
        payment.authorize("ref");
        payment.capture();

        assertThatThrownBy(() -> payment.applyRefund(new BigDecimal("100.01"))).isInstanceOf(ApiException.class);
        assertThat(payment.getRefundedAmount()).isEqualByComparingTo("0");
    }

    @Test
    void rejectsIllegalTransitions() {
        Payment failed = payment();
        failed.fail("ref", "PAYMENT_DECLINED");
        assertThatThrownBy(() -> failed.authorize("ref")).isInstanceOf(ApiException.class);
        assertThatThrownBy(failed::capture).isInstanceOf(ApiException.class);

        Payment fresh = payment();
        assertThatThrownBy(fresh::capture).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> fresh.applyRefund(BigDecimal.ONE)).isInstanceOf(ApiException.class);
    }

    @Test
    void terminalStatesHaveNoSuccessors() {
        assertThat(Arrays.stream(PaymentStatus.values()).filter(s -> s.allowedNext().isEmpty()))
                .containsExactly(PaymentStatus.FAILED, PaymentStatus.VOIDED, PaymentStatus.REFUNDED);
    }

    private static Payment payment() {
        return Payment.initiate(UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("100.00"), "USD", "SUCCESS");
    }
}
