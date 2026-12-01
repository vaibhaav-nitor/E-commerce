package com.ecommerce.order.cart;

import com.ecommerce.platform.web.ApiException;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "cart_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CartItem {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cart_id")
    private Cart cart;

    private UUID productId;
    private String sku;
    private String productName;
    private BigDecimal unitPrice;
    private int quantity;
    private String imageUrl;
    private Instant createdAt;

    static CartItem create(Cart cart, UUID productId, String sku, String productName, BigDecimal unitPrice,
            int quantity, String imageUrl) {
        CartItem item = new CartItem();
        item.id = UUID.randomUUID();
        item.cart = cart;
        item.productId = productId;
        item.sku = sku;
        item.createdAt = Instant.now();
        item.refresh(productName, unitPrice, imageUrl);
        item.changeQuantity(quantity);
        return item;
    }

    public void changeQuantity(int newQuantity) {
        if (newQuantity < 1 || newQuantity > Cart.MAX_QUANTITY_PER_LINE) {
            throw ApiException.unprocessable("INVALID_QUANTITY",
                    "Quantity must be between 1 and " + Cart.MAX_QUANTITY_PER_LINE);
        }
        this.quantity = newQuantity;
    }

    public void refresh(String productName, BigDecimal unitPrice, String imageUrl) {
        this.productName = productName;
        this.unitPrice = unitPrice;
        this.imageUrl = imageUrl;
    }

    public BigDecimal lineTotal() {
        return unitPrice.multiply(BigDecimal.valueOf(quantity));
    }
}
