package com.ecommerce.order.cart;

import com.ecommerce.platform.web.ApiException;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "carts")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Cart {

    public static final int MAX_LINES = 50;
    public static final int MAX_QUANTITY_PER_LINE = 99;

    @Id
    private UUID id;
    private UUID userId;
    private Instant createdAt;
    private Instant updatedAt;

    @OneToMany(mappedBy = "cart", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("createdAt asc, sku asc")
    private List<CartItem> items = new ArrayList<>();

    public Optional<CartItem> itemBySku(String sku) {
        return items.stream().filter(item -> item.getSku().equals(sku)).findFirst();
    }

    public CartItem item(UUID itemId) {
        return items.stream().filter(item -> item.getId().equals(itemId)).findFirst()
                .orElseThrow(() -> ApiException.notFound("Cart item"));
    }

    public void add(UUID productId, String sku, String productName, java.math.BigDecimal unitPrice, int quantity,
            String imageUrl) {
        Optional<CartItem> existing = itemBySku(sku);
        if (existing.isPresent()) {
            CartItem item = existing.get();
            item.changeQuantity(item.getQuantity() + quantity);
            item.refresh(productName, unitPrice, imageUrl);
        } else {
            if (items.size() >= MAX_LINES) {
                throw ApiException.unprocessable("CART_FULL", "A cart can hold at most " + MAX_LINES + " lines");
            }
            items.add(CartItem.create(this, productId, sku, productName, unitPrice, quantity, imageUrl));
        }
        touch();
    }

    public void remove(UUID itemId) {
        items.remove(item(itemId));
        touch();
    }

    public void clear() {
        items.clear();
        touch();
    }

    public void touch() {
        updatedAt = Instant.now();
    }
}
