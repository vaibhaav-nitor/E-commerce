package com.ecommerce.order.ordering;

import com.ecommerce.order.inventory.InventoryRepository;
import com.ecommerce.order.inventory.InventoryService;
import com.ecommerce.order.ordering.OrderViews.OrderStats;
import com.ecommerce.order.ordering.OrderViews.OrderView;
import com.ecommerce.platform.security.CurrentUser;
import com.ecommerce.platform.web.ApiException;
import com.ecommerce.platform.web.PageResponse;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Queries and the transitions requested by people. Event-driven ones are in OrderSaga. */
@Service
public class OrderService {

    private static final Set<OrderStatus> ADMIN_TARGETS =
            EnumSet.of(OrderStatus.PROCESSING, OrderStatus.SHIPPED, OrderStatus.DELIVERED);
    private static final int LOW_STOCK_THRESHOLD = 5;

    private final OrderRepository orders;
    private final InventoryService inventory;
    private final InventoryRepository stock;
    private final OrderEvents events;

    public OrderService(OrderRepository orders, InventoryService inventory, InventoryRepository stock,
            OrderEvents events) {
        this.orders = orders;
        this.inventory = inventory;
        this.stock = stock;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public OrderView get(UUID orderId, CurrentUser caller) {
        Order order = orders.findById(orderId).orElseThrow(() -> ApiException.notFound("Order"));
        caller.requireOwnerOrAdmin(order.getUserId(), "Order");
        return OrderView.from(order);
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderView> search(UUID userId, OrderStatus status, Pageable pageable) {
        return PageResponse.from(orders.search(userId, status, pageable), OrderView::from);
    }

    @Transactional
    public OrderView cancel(UUID orderId, CurrentUser caller, String reason) {
        Order order = orders.lockById(orderId).orElseThrow(() -> ApiException.notFound("Order"));
        caller.requireOwnerOrAdmin(order.getUserId(), "Order");
        if (order.getStatus() == OrderStatus.CANCELLED) {
            return OrderView.from(order);
        }
        if (!caller.admin() && !order.getStatus().customerMayCancel()) {
            throw ApiException.conflict("ORDER_NOT_CANCELLABLE",
                    "An order in status " + order.getStatus() + " can no longer be cancelled");
        }
        String recorded = reason == null || reason.isBlank()
                ? (caller.admin() ? "CANCELLED_BY_ADMIN" : "CANCELLED_BY_CUSTOMER")
                : reason.strip();
        cancelLocked(order, recorded, caller.id().toString());
        return OrderView.from(order);
    }

    @Transactional
    public OrderView advance(UUID orderId, OrderStatus target, String reason, CurrentUser admin) {
        if (!ADMIN_TARGETS.contains(target)) {
            throw ApiException.unprocessable("STATUS_NOT_ASSIGNABLE",
                    "Only PROCESSING, SHIPPED and DELIVERED can be set directly");
        }
        Order order = orders.lockById(orderId).orElseThrow(() -> ApiException.notFound("Order"));
        order.transitionTo(target, reason, admin.id().toString());
        return OrderView.from(order);
    }

    /** Compensation shared by every cancellation path. The caller must hold the order lock. */
    void cancelLocked(Order order, String reason, String changedBy) {
        OrderStatus previous = order.getStatus();
        order.transitionTo(OrderStatus.CANCELLED, reason, changedBy);
        inventory.release(order.getId());
        events.cancelled(order, previous);
    }

    @Transactional(readOnly = true)
    public OrderStats stats() {
        Map<OrderStatus, Long> counts = new EnumMap<>(OrderStatus.class);
        for (OrderStatus status : OrderStatus.values()) {
            counts.put(status, orders.countByStatus(status));
        }
        return new OrderStats(counts,
                orders.sumTotals(EnumSet.of(OrderStatus.CONFIRMED, OrderStatus.PROCESSING, OrderStatus.SHIPPED,
                        OrderStatus.DELIVERED)),
                "USD", stock.countLowStock(LOW_STOCK_THRESHOLD));
    }
}
