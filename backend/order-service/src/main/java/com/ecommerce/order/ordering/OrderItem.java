package com.ecommerce.order.ordering;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "order_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OrderItem {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id")
    private Order order;

    private UUID productId;
    private String sku;
    private String productName;
    private BigDecimal unitPrice;
    private int quantity;
    private BigDecimal lineTotal;
    private int lineNumber;

    static OrderItem snapshot(Order order, Order.Line line, int lineNumber) {
        OrderItem item = new OrderItem();
        item.id = UUID.randomUUID();
        item.order = order;
        item.productId = line.productId();
        item.sku = line.sku();
        item.productName = line.productName();
        item.unitPrice = line.unitPrice();
        item.quantity = line.quantity();
        item.lineTotal = line.unitPrice().multiply(BigDecimal.valueOf(line.quantity()));
        item.lineNumber = lineNumber;
        return item;
    }
}
