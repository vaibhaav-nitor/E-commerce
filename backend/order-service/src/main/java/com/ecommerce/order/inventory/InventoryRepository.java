package com.ecommerce.order.inventory;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

/**
 * Stock is changed only through single conditional statements. Each takes the row lock, checks
 * the condition and writes atomically, so there is no read-then-write window to oversell in.
 */
@Repository
public class InventoryRepository {

    public enum ReservationStatus {
        RESERVED,
        COMMITTED,
        RELEASED
    }

    public record Reservation(UUID id, String sku, int quantity, ReservationStatus status) {
    }

    private static final RowMapper<StockLevel> STOCK = (rs, i) -> {
        Timestamp updatedAt = rs.getTimestamp("updated_at");
        return new StockLevel(rs.getString("sku"), rs.getInt("quantity_on_hand"), rs.getInt("quantity_reserved"),
                updatedAt.toInstant());
    };

    private final JdbcTemplate jdbc;

    public InventoryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<StockLevel> find(String sku) {
        return jdbc.query("SELECT * FROM inventory WHERE sku = ?", STOCK, sku).stream().findFirst();
    }

    public List<StockLevel> findPage(int size, long offset) {
        return jdbc.query("SELECT * FROM inventory ORDER BY sku LIMIT ? OFFSET ?", STOCK, size, offset);
    }

    public long count() {
        return value(jdbc.queryForObject("SELECT count(*) FROM inventory", Long.class));
    }

    public long countLowStock(int threshold) {
        return value(jdbc.queryForObject(
                "SELECT count(*) FROM inventory WHERE quantity_on_hand - quantity_reserved <= ?", Long.class,
                threshold));
    }

    /** @return false if the SKU already exists */
    public boolean insertIfAbsent(String sku, int quantity) {
        return jdbc.update("INSERT INTO inventory (sku, quantity_on_hand) VALUES (?, ?) ON CONFLICT DO NOTHING",
                sku, quantity) == 1;
    }

    /** @return false if the SKU is unknown or the new figure is below what is already reserved */
    public boolean setOnHand(String sku, int quantity) {
        return jdbc.update("""
                UPDATE inventory SET quantity_on_hand = ?, updated_at = now()
                WHERE sku = ? AND quantity_reserved <= ?""", quantity, sku, quantity) == 1;
    }

    boolean tryReserve(String sku, int quantity) {
        return jdbc.update("""
                UPDATE inventory SET quantity_reserved = quantity_reserved + ?, updated_at = now()
                WHERE sku = ? AND quantity_on_hand - quantity_reserved >= ?""", quantity, sku, quantity) == 1;
    }

    void releaseReserved(String sku, int quantity) {
        require(jdbc.update("""
                UPDATE inventory SET quantity_reserved = quantity_reserved - ?, updated_at = now()
                WHERE sku = ? AND quantity_reserved >= ?""", quantity, sku, quantity), sku);
    }

    void commitReserved(String sku, int quantity) {
        require(jdbc.update("""
                UPDATE inventory SET quantity_reserved = quantity_reserved - ?,
                    quantity_on_hand = quantity_on_hand - ?, updated_at = now()
                WHERE sku = ? AND quantity_reserved >= ?""", quantity, quantity, sku, quantity), sku);
    }

    void restock(String sku, int quantity) {
        require(jdbc.update("""
                UPDATE inventory SET quantity_on_hand = quantity_on_hand + ?, updated_at = now()
                WHERE sku = ?""", quantity, sku), sku);
    }

    void insertReservation(UUID orderId, String sku, int quantity) {
        jdbc.update("""
                INSERT INTO inventory_reservations (id, order_id, sku, quantity, status)
                VALUES (?, ?, ?, ?, 'RESERVED')""", UUID.randomUUID(), orderId, sku, quantity);
    }

    /** Locked and ordered by SKU, the same order used when reserving. */
    List<Reservation> lockReservations(UUID orderId) {
        return jdbc.query("""
                SELECT id, sku, quantity, status FROM inventory_reservations
                WHERE order_id = ? ORDER BY sku FOR UPDATE""",
                (rs, i) -> new Reservation(rs.getObject("id", UUID.class), rs.getString("sku"),
                        rs.getInt("quantity"), ReservationStatus.valueOf(rs.getString("status"))),
                orderId);
    }

    void setReservationStatus(UUID reservationId, ReservationStatus status) {
        jdbc.update("UPDATE inventory_reservations SET status = ?, updated_at = ? WHERE id = ?", status.name(),
                Timestamp.from(Instant.now()), reservationId);
    }

    private static void require(int updatedRows, String sku) {
        if (updatedRows != 1) {
            throw new IllegalStateException("Inventory for " + sku + " is inconsistent with its reservation");
        }
    }

    private static long value(Long count) {
        return count == null ? 0 : count;
    }
}
