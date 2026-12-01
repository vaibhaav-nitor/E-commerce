package com.ecommerce.order.inventory;

import java.time.Instant;

public record StockLevel(String sku, int quantityOnHand, int quantityReserved, Instant updatedAt) {

    public int available() {
        return quantityOnHand - quantityReserved;
    }
}
