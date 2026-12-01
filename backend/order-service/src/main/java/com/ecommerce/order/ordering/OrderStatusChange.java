package com.ecommerce.order.ordering;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "order_status_history")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrderStatusChange {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id")
    private Order order;

    @Enumerated(EnumType.STRING)
    private OrderStatus fromStatus;

    @Enumerated(EnumType.STRING)
    private OrderStatus toStatus;

    private String reason;
    private String changedBy;
    private int sequence;
    private Instant createdAt;

    static OrderStatusChange of(Order order, OrderStatus from, OrderStatus to, String reason, String changedBy,
            int sequence) {
        OrderStatusChange change = new OrderStatusChange();
        change.id = UUID.randomUUID();
        change.order = order;
        change.fromStatus = from;
        change.toStatus = to;
        change.reason = reason;
        change.changedBy = changedBy;
        change.sequence = sequence;
        change.createdAt = Instant.now();
        return change;
    }
}
