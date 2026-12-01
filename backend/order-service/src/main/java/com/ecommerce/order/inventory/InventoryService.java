package com.ecommerce.order.inventory;

import com.ecommerce.order.inventory.InventoryRepository.Reservation;
import com.ecommerce.order.inventory.InventoryRepository.ReservationStatus;
import com.ecommerce.platform.web.ApiError;
import com.ecommerce.platform.web.ApiException;
import com.ecommerce.platform.web.PageResponse;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryService {

    private static final Logger log = LoggerFactory.getLogger(InventoryService.class);

    private final InventoryRepository inventory;
    private final Counter reservationFailures;

    public InventoryService(InventoryRepository inventory, MeterRegistry meters) {
        this.inventory = inventory;
        this.reservationFailures = Counter.builder("inventory.reservation.failures")
                .description("Checkouts rejected for lack of stock")
                .register(meters);
    }

    @Transactional(readOnly = true)
    public StockLevel get(String sku) {
        return inventory.find(sku).orElseThrow(() -> ApiException.notFound("Inventory record"));
    }

    @Transactional(readOnly = true)
    public int available(String sku) {
        return inventory.find(sku).map(StockLevel::available).orElse(0);
    }

    @Transactional(readOnly = true)
    public PageResponse<StockLevel> list(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw ApiException.badRequest("INVALID_PARAMETER", "page must be >= 0 and size between 1 and 100");
        }
        long total = inventory.count();
        return new PageResponse<>(inventory.findPage(size, (long) page * size), page, size, total,
                (int) Math.ceil((double) total / size));
    }

    @Transactional
    public StockLevel create(String sku, int quantity) {
        if (!inventory.insertIfAbsent(sku, quantity)) {
            throw ApiException.conflict("INVENTORY_EXISTS", "An inventory record for this SKU already exists");
        }
        return get(sku);
    }

    @Transactional
    public StockLevel setOnHand(String sku, int quantity) {
        if (!inventory.setOnHand(sku, quantity)) {
            StockLevel current = get(sku);
            throw ApiException.conflict("QUANTITY_BELOW_RESERVED",
                    "On-hand quantity cannot be lower than the " + current.quantityReserved() + " units reserved");
        }
        return get(sku);
    }

    /** Creates a zero-stock record for a SKU first seen in the catalogue. */
    @Transactional
    public void ensureExists(String sku) {
        if (inventory.insertIfAbsent(sku, 0)) {
            log.info("Created inventory record for new SKU {}", sku);
        }
    }

    /**
     * All-or-nothing reservation for an order. Must join the order transaction: a shortage throws,
     * which rolls back any lines already reserved.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void reserve(UUID orderId, Map<String, Integer> quantitiesBySku) {
        // A consistent lock order prevents deadlocks between concurrent checkouts.
        SortedMap<String, Integer> sorted = new TreeMap<>(quantitiesBySku);
        List<ApiError.Detail> shortages = new ArrayList<>();
        sorted.forEach((sku, quantity) -> {
            if (!inventory.tryReserve(sku, quantity)) {
                int available = inventory.find(sku).map(StockLevel::available).orElse(0);
                shortages.add(new ApiError.Detail(sku, "requested " + quantity + ", available " + available));
            }
        });
        if (!shortages.isEmpty()) {
            reservationFailures.increment();
            throw new ApiException(HttpStatus.CONFLICT, "INSUFFICIENT_STOCK",
                    "There is not enough stock for one or more items", shortages);
        }
        sorted.forEach((sku, quantity) -> inventory.insertReservation(orderId, sku, quantity));
    }

    /** Payment succeeded: reserved units leave stock. Safe to repeat. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void commit(UUID orderId) {
        for (Reservation reservation : inventory.lockReservations(orderId)) {
            if (reservation.status() == ReservationStatus.RESERVED) {
                inventory.commitReserved(reservation.sku(), reservation.quantity());
                inventory.setReservationStatus(reservation.id(), ReservationStatus.COMMITTED);
            }
        }
    }

    /** Order cancelled: return units whether or not they were committed. Safe to repeat. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void release(UUID orderId) {
        for (Reservation reservation : inventory.lockReservations(orderId)) {
            switch (reservation.status()) {
                case RESERVED -> inventory.releaseReserved(reservation.sku(), reservation.quantity());
                case COMMITTED -> inventory.restock(reservation.sku(), reservation.quantity());
                case RELEASED -> {
                    continue;
                }
            }
            inventory.setReservationStatus(reservation.id(), ReservationStatus.RELEASED);
        }
    }
}
