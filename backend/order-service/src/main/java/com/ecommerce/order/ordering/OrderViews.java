package com.ecommerce.order.ordering;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class OrderViews {

    private OrderViews() {
    }

    public record ItemView(UUID productId, String sku, String productName, BigDecimal unitPrice, int quantity,
            BigDecimal lineTotal) {
    }

    public record HistoryView(OrderStatus fromStatus, OrderStatus toStatus, String reason, Instant at) {
    }

    public record OrderView(UUID id, String orderNumber, UUID userId, OrderStatus status, BigDecimal subtotal,
            BigDecimal shippingFee, BigDecimal total, String currency, ShippingAddress shippingAddress,
            UUID paymentId, String cancellationReason, List<ItemView> items, List<HistoryView> history,
            Instant createdAt, Instant updatedAt) {

        public static OrderView from(Order o) {
            return new OrderView(o.getId(), o.getOrderNumber(), o.getUserId(), o.getStatus(), o.getSubtotal(),
                    o.getShippingFee(), o.getTotal(), o.getCurrency(), o.getShippingAddress(), o.getPaymentId(),
                    o.getCancellationReason(),
                    o.getItems().stream()
                            .map(i -> new ItemView(i.getProductId(), i.getSku(), i.getProductName(),
                                    i.getUnitPrice(), i.getQuantity(), i.getLineTotal()))
                            .toList(),
                    o.getHistory().stream()
                            .map(h -> new HistoryView(h.getFromStatus(), h.getToStatus(), h.getReason(),
                                    h.getCreatedAt()))
                            .toList(),
                    o.getCreatedAt(), o.getUpdatedAt());
        }
    }

    public record OrderStats(Map<OrderStatus, Long> ordersByStatus, BigDecimal revenue, String currency,
            long lowStockSkus) {
    }
}
