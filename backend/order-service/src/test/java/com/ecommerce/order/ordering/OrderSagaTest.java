package com.ecommerce.order.ordering;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ecommerce.order.cart.PriceCalculator;
import com.ecommerce.order.inventory.InventoryService;
import com.ecommerce.platform.messaging.InvalidEventException;
import com.ecommerce.platform.messaging.ProcessedEventStore;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OrderSagaTest {

    @Mock OrderRepository orders;
    @Mock OrderService orderService;
    @Mock InventoryService inventory;
    @Mock OrderEvents events;
    @Mock ProcessedEventStore processedEvents;

    private OrderSaga saga;
    private Order order;
    private final UUID eventId = UUID.randomUUID();
    private final UUID paymentId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        saga = new OrderSaga(orders, orderService, inventory, events, processedEvents);
        order = Order.create(UUID.randomUUID(),
                List.of(new Order.Line(UUID.randomUUID(), "SKU-1", "Thing", new BigDecimal("30.00"), 2)),
                new PriceCalculator.Totals(new BigDecimal("60.00"), new BigDecimal("0.00"),
                        new BigDecimal("60.00")),
                "USD", new ShippingAddress("R", "L1", null, "City", null, "12345", "US", null));
        order.transitionTo(OrderStatus.PENDING_PAYMENT, null, "test");
    }

    @Test
    void authorisationCommitsStockAndConfirms() {
        awaiting(true);

        saga.onPaymentAuthorized(eventId, order.getId(), paymentId, new BigDecimal("60.0"));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(order.getPaymentId()).isEqualTo(paymentId);
        verify(inventory).commit(order.getId());
        verify(events).confirmed(order);
    }

    @Test
    void aFailedPaymentCompensates() {
        awaiting(true);

        saga.onPaymentFailed(eventId, order.getId(), paymentId, "PAYMENT_DECLINED");

        verify(orderService).cancelLocked(order, "PAYMENT_DECLINED", "payment-service");
    }

    @Test
    void aRedeliveredEventDoesNothing() {
        when(processedEvents.markProcessed(any(), any())).thenReturn(false);

        saga.onPaymentAuthorized(eventId, order.getId(), paymentId, new BigDecimal("60.00"));

        verifyNoInteractions(orders, inventory, events);
    }

    @Test
    void aLateAuthorisationCannotReviveACancelledOrder() {
        order.transitionTo(OrderStatus.CANCELLED, "PAYMENT_TIMEOUT", "test");
        awaiting(true);

        saga.onPaymentAuthorized(eventId, order.getId(), paymentId, new BigDecimal("60.00"));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        verify(inventory, never()).commit(any());
    }

    @Test
    void anAuthorisationForTheWrongAmountIsRejected() {
        awaiting(true);

        assertThatThrownBy(() -> saga.onPaymentAuthorized(eventId, order.getId(), paymentId, BigDecimal.ONE))
                .isInstanceOf(InvalidEventException.class);
        verify(inventory, never()).commit(any());
    }

    private void awaiting(boolean unprocessed) {
        when(processedEvents.markProcessed(any(), any())).thenReturn(unprocessed);
        when(orders.lockById(order.getId())).thenReturn(Optional.of(order));
    }
}
