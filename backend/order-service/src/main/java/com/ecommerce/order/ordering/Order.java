package com.ecommerce.order.ordering;

import com.ecommerce.order.cart.PriceCalculator;
import com.ecommerce.platform.web.ApiException;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.BatchSize;

@Entity
@Table(name = "orders")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Order {

    private static final DateTimeFormatter DATE = DateTimeFormatter.BASIC_ISO_DATE.withZone(ZoneOffset.UTC);

    @Id
    private UUID id;
    private String orderNumber;
    private UUID userId;

    @Enumerated(EnumType.STRING)
    private OrderStatus status;

    private BigDecimal subtotal;
    private BigDecimal shippingFee;
    private BigDecimal total;
    private String currency;

    @Embedded
    private ShippingAddress shippingAddress;

    private UUID paymentId;
    private String cancellationReason;

    @Version
    private Long version;

    private Instant createdAt;
    private Instant updatedAt;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNumber asc")
    @BatchSize(size = 50)
    private List<OrderItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sequence asc")
    @BatchSize(size = 50)
    private List<OrderStatusChange> history = new ArrayList<>();

    public record Line(UUID productId, String sku, String productName, BigDecimal unitPrice, int quantity) {
    }

    public static Order create(UUID userId, List<Line> lines, PriceCalculator.Totals totals, String currency,
            ShippingAddress address) {
        Order order = new Order();
        order.id = UUID.randomUUID();
        order.createdAt = Instant.now();
        order.updatedAt = order.createdAt;
        order.orderNumber = "ORD-" + DATE.format(order.createdAt) + "-"
                + order.id.toString().substring(0, 8).toUpperCase(java.util.Locale.ROOT);
        order.userId = userId;
        order.status = OrderStatus.CREATED;
        order.subtotal = totals.subtotal();
        order.shippingFee = totals.shippingFee();
        order.total = totals.total();
        order.currency = currency;
        order.shippingAddress = address;
        for (Line line : lines) {
            order.items.add(OrderItem.snapshot(order, line, order.items.size() + 1));
        }
        order.record(null, OrderStatus.CREATED, null, userId.toString());
        return order;
    }

    public void transitionTo(OrderStatus target, String reason, String changedBy) {
        if (!status.canMoveTo(target)) {
            throw ApiException.conflict("INVALID_STATUS_TRANSITION",
                    "An order cannot move from " + status + " to " + target);
        }
        record(status, target, reason, changedBy);
        status = target;
        if (target == OrderStatus.CANCELLED) {
            cancellationReason = reason;
        }
        updatedAt = Instant.now();
    }

    public void attachPayment(UUID paymentId) {
        this.paymentId = paymentId;
    }

    private void record(OrderStatus from, OrderStatus to, String reason, String changedBy) {
        history.add(OrderStatusChange.of(this, from, to, reason, changedBy, history.size() + 1));
    }
}
