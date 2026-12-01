package com.ecommerce.order.ordering;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class OrderStatusTest {

    @Test
    void followsTheHappyPath() {
        assertThat(OrderStatus.CREATED.canMoveTo(OrderStatus.PENDING_PAYMENT)).isTrue();
        assertThat(OrderStatus.PENDING_PAYMENT.canMoveTo(OrderStatus.CONFIRMED)).isTrue();
        assertThat(OrderStatus.CONFIRMED.canMoveTo(OrderStatus.PROCESSING)).isTrue();
        assertThat(OrderStatus.PROCESSING.canMoveTo(OrderStatus.SHIPPED)).isTrue();
        assertThat(OrderStatus.SHIPPED.canMoveTo(OrderStatus.DELIVERED)).isTrue();
    }

    @Test
    void terminalStatesNeverChange() {
        assertThat(OrderStatus.CANCELLED.allowedNext()).isEmpty();
        assertThat(OrderStatus.DELIVERED.allowedNext()).isEmpty();
    }

    @Test
    void anOrderCannotBeConfirmedWithoutAwaitingPayment() {
        assertThat(Arrays.stream(OrderStatus.values()).filter(s -> s.canMoveTo(OrderStatus.CONFIRMED)))
                .containsExactly(OrderStatus.PENDING_PAYMENT);
    }

    @Test
    void customersMayOnlyCancelBeforeFulfilmentStarts() {
        assertThat(Arrays.stream(OrderStatus.values()).filter(OrderStatus::customerMayCancel))
                .containsExactly(OrderStatus.PENDING_PAYMENT, OrderStatus.CONFIRMED);
    }
}
