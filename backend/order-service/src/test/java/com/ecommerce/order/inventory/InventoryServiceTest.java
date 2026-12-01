package com.ecommerce.order.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ecommerce.order.inventory.InventoryRepository.Reservation;
import com.ecommerce.order.inventory.InventoryRepository.ReservationStatus;
import com.ecommerce.platform.web.ApiException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

    @Mock InventoryRepository repository;

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final UUID orderId = UUID.randomUUID();
    private InventoryService service;

    @BeforeEach
    void setUp() {
        service = new InventoryService(repository, meters);
    }

    @Test
    void reservesInSkuOrderToAvoidDeadlocks() {
        when(repository.tryReserve(anyString(), anyInt())).thenReturn(true);

        service.reserve(orderId, Map.of("B", 1, "C", 1, "A", 2));

        InOrder order = inOrder(repository);
        order.verify(repository).tryReserve("A", 2);
        order.verify(repository).tryReserve("B", 1);
        order.verify(repository).tryReserve("C", 1);
    }

    @Test
    void aShortageReportsEveryShortLineAndRecordsNoReservation() {
        when(repository.tryReserve("A", 5)).thenReturn(false);
        when(repository.tryReserve("B", 1)).thenReturn(true);
        when(repository.find("A")).thenReturn(Optional.of(new StockLevel("A", 3, 1, Instant.now())));

        assertThatThrownBy(() -> service.reserve(orderId, Map.of("A", 5, "B", 1)))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.code()).isEqualTo("INSUFFICIENT_STOCK");
                    assertThat(ex.details()).singleElement()
                            .satisfies(d -> assertThat(d.message()).isEqualTo("requested 5, available 2"));
                });
        verify(repository, never()).insertReservation(any(), anyString(), anyInt());
        assertThat(meters.counter("inventory.reservation.failures").count()).isEqualTo(1);
    }

    @Test
    void releaseReturnsReservedStockRestocksCommittedStockAndSkipsReleased() {
        UUID reserved = UUID.randomUUID();
        UUID committed = UUID.randomUUID();
        when(repository.lockReservations(orderId)).thenReturn(List.of(
                new Reservation(reserved, "A", 1, ReservationStatus.RESERVED),
                new Reservation(committed, "B", 2, ReservationStatus.COMMITTED),
                new Reservation(UUID.randomUUID(), "C", 3, ReservationStatus.RELEASED)));

        service.release(orderId);

        verify(repository).releaseReserved("A", 1);
        verify(repository).restock("B", 2);
        verify(repository).setReservationStatus(reserved, ReservationStatus.RELEASED);
        verify(repository).setReservationStatus(committed, ReservationStatus.RELEASED);
        verify(repository, never()).releaseReserved("C", 3);
        verify(repository, never()).restock("C", 3);
    }

    @Test
    void commitOnlyTouchesReservedLines() {
        when(repository.lockReservations(orderId)).thenReturn(List.of(
                new Reservation(UUID.randomUUID(), "A", 1, ReservationStatus.COMMITTED)));

        service.commit(orderId);

        verify(repository, never()).commitReserved(anyString(), anyInt());
    }
}
