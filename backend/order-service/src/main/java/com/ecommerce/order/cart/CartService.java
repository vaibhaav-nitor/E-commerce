package com.ecommerce.order.cart;

import com.ecommerce.order.catalog.ProductCatalogClient;
import com.ecommerce.order.catalog.ProductCatalogClient.CatalogItem;
import com.ecommerce.order.inventory.InventoryService;
import com.ecommerce.platform.web.ApiError;
import com.ecommerce.platform.web.ApiException;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Uses explicit transactions so that the product lookup is always made before a transaction
 * starts. Stock checks here are advisory; checkout performs the authoritative reservation.
 */
@Service
public class CartService {

    public static final String CURRENCY = "USD";

    public record CartLine(UUID id, UUID productId, String sku, String productName, BigDecimal unitPrice,
            int quantity, BigDecimal lineTotal, String imageUrl) {
    }

    public record CartView(List<CartLine> items, int itemCount, BigDecimal subtotal, BigDecimal shippingFee,
            BigDecimal total, String currency) {
    }

    private final CartRepository carts;
    private final ProductCatalogClient catalog;
    private final InventoryService inventory;
    private final PriceCalculator calculator;
    private final TransactionTemplate transaction;

    public CartService(CartRepository carts, ProductCatalogClient catalog, InventoryService inventory,
            PriceCalculator calculator, PlatformTransactionManager transactionManager) {
        this.carts = carts;
        this.catalog = catalog;
        this.inventory = inventory;
        this.calculator = calculator;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    public CartView view(UUID userId) {
        return transaction.execute(status -> carts.findByUserId(userId).map(this::toView)
                .orElseGet(() -> toView(List.of())));
    }

    public CartView addItem(UUID userId, String sku, int quantity) {
        CatalogItem item = requirePurchasable(sku);
        return mutate(userId, cart -> {
            int requested = quantity + cart.itemBySku(sku).map(CartItem::getQuantity).orElse(0);
            requireStock(sku, requested);
            cart.add(item.productId(), sku, item.displayName(), item.price(), quantity, item.imageUrl());
        });
    }

    public CartView updateItem(UUID userId, UUID itemId, int quantity) {
        return mutate(userId, cart -> {
            CartItem item = cart.item(itemId);
            // Reducing a line is always allowed, even if stock has since fallen further.
            if (quantity > item.getQuantity()) {
                requireStock(item.getSku(), quantity);
            }
            item.changeQuantity(quantity);
            cart.touch();
        });
    }

    public CartView removeItem(UUID userId, UUID itemId) {
        return mutate(userId, cart -> cart.remove(itemId));
    }

    public void clear(UUID userId) {
        mutate(userId, Cart::clear);
    }

    private CatalogItem requirePurchasable(String sku) {
        CatalogItem item = catalog.findBySku(sku).orElse(null);
        if (item == null || !item.purchasable()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "PRODUCT_UNAVAILABLE",
                    "This product is not available", List.of(new ApiError.Detail(sku, "not available")));
        }
        return item;
    }

    private void requireStock(String sku, int requested) {
        int available = inventory.available(sku);
        if (requested > available) {
            throw new ApiException(HttpStatus.CONFLICT, "INSUFFICIENT_STOCK", "There is not enough stock",
                    List.of(new ApiError.Detail(sku, "requested " + requested + ", available " + available)));
        }
    }

    private CartView mutate(UUID userId, Consumer<Cart> change) {
        return transaction.execute(status -> {
            carts.insertIfAbsent(UUID.randomUUID(), userId);
            Cart cart = carts.lockByUserId(userId).orElseThrow();
            change.accept(cart);
            carts.flush();
            return toView(cart);
        });
    }

    private CartView toView(Cart cart) {
        return toView(cart.getItems().stream()
                .map(i -> new CartLine(i.getId(), i.getProductId(), i.getSku(), i.getProductName(),
                        i.getUnitPrice(), i.getQuantity(), i.lineTotal(), i.getImageUrl()))
                .toList());
    }

    private CartView toView(List<CartLine> lines) {
        PriceCalculator.Totals totals = calculator.totals(
                lines.stream().map(l -> new PriceCalculator.Line(l.unitPrice(), l.quantity())).toList());
        return new CartView(lines, lines.stream().mapToInt(CartLine::quantity).sum(), totals.subtotal(),
                totals.shippingFee(), totals.total(), CURRENCY);
    }
}
