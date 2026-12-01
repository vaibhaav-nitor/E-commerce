package com.ecommerce.order.checkout;

import com.ecommerce.order.cart.Cart;
import com.ecommerce.order.cart.CartItem;
import com.ecommerce.order.cart.CartRepository;
import com.ecommerce.order.cart.CartService;
import com.ecommerce.order.cart.PriceCalculator;
import com.ecommerce.order.catalog.ProductCatalogClient;
import com.ecommerce.order.catalog.ProductCatalogClient.CatalogItem;
import com.ecommerce.order.config.OrderServiceProperties;
import com.ecommerce.order.inventory.InventoryService;
import com.ecommerce.order.ordering.Order;
import com.ecommerce.order.ordering.OrderEvents;
import com.ecommerce.order.ordering.OrderRepository;
import com.ecommerce.order.ordering.OrderStatus;
import com.ecommerce.order.ordering.OrderViews.OrderView;
import com.ecommerce.platform.idempotency.IdempotencyStore;
import com.ecommerce.platform.web.ApiError;
import com.ecommerce.platform.web.ApiException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Starts the saga in three steps so that no database transaction is open during the remote call:
 * snapshot the cart, validate it against the catalogue, then reserve stock and create the order
 * in one local transaction.
 */
@Service
public class CheckoutService {

    private static final String SCOPE = "checkout";
    private static final Logger log = LoggerFactory.getLogger(CheckoutService.class);

    public record Result(OrderView order, boolean replayed) {
    }

    private record Snapshot(UUID productId, String sku, String productName, BigDecimal unitPrice, int quantity) {
    }

    private final CartRepository carts;
    private final OrderRepository orders;
    private final OrderEvents events;
    private final InventoryService inventory;
    private final ProductCatalogClient catalog;
    private final PriceCalculator calculator;
    private final IdempotencyStore idempotency;
    private final OrderServiceProperties properties;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transaction;
    private final Counter ordersCreated;

    public CheckoutService(CartRepository carts, OrderRepository orders, OrderEvents events,
            InventoryService inventory, ProductCatalogClient catalog, PriceCalculator calculator,
            IdempotencyStore idempotency, OrderServiceProperties properties, ObjectMapper objectMapper,
            PlatformTransactionManager transactionManager, MeterRegistry meters) {
        this.carts = carts;
        this.orders = orders;
        this.events = events;
        this.inventory = inventory;
        this.catalog = catalog;
        this.calculator = calculator;
        this.idempotency = idempotency;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.transaction = new TransactionTemplate(transactionManager);
        this.ordersCreated = Counter.builder("orders.created").description("Orders created by checkout")
                .register(meters);
    }

    public Result checkout(UUID userId, String idempotencyKey, CheckoutRequest request) {
        PaymentSimulation simulation = resolveSimulation(request.paymentSimulation());
        IdempotencyStore.Claim claim = idempotency.claim(SCOPE, userId, idempotencyKey,
                IdempotencyStore.hash(canonical(request)));
        if (claim.isReplay()) {
            return new Result(load(claim.resourceId()), true);
        }
        try {
            List<Snapshot> snapshot = snapshotCart(userId);
            validateAgainstCatalogue(userId, snapshot);
            OrderView created = transaction.execute(status -> createOrder(userId, snapshot, request, simulation,
                    claim));
            ordersCreated.increment();
            log.info("Order {} created and awaiting payment", created.id());
            return new Result(created, false);
        } catch (RuntimeException ex) {
            // Nothing was committed, so the client may retry with the same key.
            releaseQuietly(claim, ex);
            throw ex;
        }
    }

    private List<Snapshot> snapshotCart(UUID userId) {
        List<Snapshot> snapshot = transaction.execute(status -> carts.findByUserId(userId)
                .map(cart -> cart.getItems().stream().map(CheckoutService::toSnapshot).toList())
                .orElse(List.of()));
        if (snapshot.isEmpty()) {
            throw ApiException.unprocessable("CART_EMPTY", "Your cart is empty");
        }
        return snapshot;
    }

    /** No transaction is open here. */
    private void validateAgainstCatalogue(UUID userId, List<Snapshot> snapshot) {
        Map<String, CatalogItem> current = new LinkedHashMap<>();
        List<ApiError.Detail> unavailable = new ArrayList<>();
        for (Snapshot line : snapshot) {
            CatalogItem item = catalog.findBySku(line.sku()).orElse(null);
            if (item == null || !item.purchasable()) {
                unavailable.add(new ApiError.Detail(line.sku(), "not available"));
            } else {
                current.put(line.sku(), item);
            }
        }
        if (!unavailable.isEmpty()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "PRODUCT_UNAVAILABLE",
                    "One or more items are no longer available", unavailable);
        }
        List<ApiError.Detail> repriced = snapshot.stream()
                .filter(line -> current.get(line.sku()).price().compareTo(line.unitPrice()) != 0)
                .map(line -> new ApiError.Detail(line.sku(),
                        "price changed from " + line.unitPrice() + " to " + current.get(line.sku()).price()))
                .toList();
        if (!repriced.isEmpty()) {
            // Update the cart so the customer sees, and must accept, the new prices.
            transaction.executeWithoutResult(status -> carts.lockByUserId(userId).ifPresent(cart -> {
                cart.getItems().stream().filter(i -> current.containsKey(i.getSku())).forEach(i -> {
                    CatalogItem item = current.get(i.getSku());
                    i.refresh(item.displayName(), item.price(), item.imageUrl());
                });
                cart.touch();
            }));
            throw new ApiException(HttpStatus.CONFLICT, "PRICE_CHANGED",
                    "Prices have changed. Review your cart and check out again", repriced);
        }
    }

    private OrderView createOrder(UUID userId, List<Snapshot> validated, CheckoutRequest request,
            PaymentSimulation simulation, IdempotencyStore.Claim claim) {
        Cart cart = carts.lockByUserId(userId)
                .orElseThrow(() -> ApiException.unprocessable("CART_EMPTY", "Your cart is empty"));
        // The lock also serialises two checkouts with different keys: the second finds it changed.
        if (!cart.getItems().stream().map(CheckoutService::toSnapshot).toList().equals(validated)) {
            throw ApiException.conflict("CART_CHANGED", "Your cart changed during checkout; please retry");
        }
        PriceCalculator.Totals totals = calculator.totals(validated.stream()
                .map(l -> new PriceCalculator.Line(l.unitPrice(), l.quantity()))
                .toList());
        Order order = Order.create(userId, validated.stream()
                        .map(l -> new Order.Line(l.productId(), l.sku(), l.productName(), l.unitPrice(),
                                l.quantity()))
                        .toList(),
                totals, CartService.CURRENCY, request.shippingAddress());
        order.transitionTo(OrderStatus.PENDING_PAYMENT, "Stock reserved", "order-service");
        orders.saveAndFlush(order);
        inventory.reserve(order.getId(),
                validated.stream().collect(Collectors.toMap(Snapshot::sku, Snapshot::quantity)));
        events.created(order, simulation.name());
        cart.clear();
        idempotency.complete(claim, order.getId());
        return OrderView.from(order);
    }

    private OrderView load(UUID orderId) {
        return transaction.execute(status -> orders.findById(orderId).map(OrderView::from)
                .orElseThrow(() -> ApiException.notFound("Order")));
    }

    private PaymentSimulation resolveSimulation(PaymentSimulation requested) {
        if (requested == null) {
            return PaymentSimulation.SUCCESS;
        }
        if (requested != PaymentSimulation.SUCCESS && !properties.paymentSimulationEnabled()) {
            throw ApiException.unprocessable("SIMULATION_DISABLED", "Payment simulation is disabled");
        }
        return requested;
    }

    private String canonical(CheckoutRequest request) {
        try {
            return objectMapper.writeValueAsString(request);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private void releaseQuietly(IdempotencyStore.Claim claim, RuntimeException cause) {
        try {
            idempotency.release(claim);
        } catch (RuntimeException releaseFailure) {
            // The lock expires on its own; keep the original error.
            log.warn("Could not release idempotency claim", releaseFailure);
            cause.addSuppressed(releaseFailure);
        }
    }

    private static Snapshot toSnapshot(CartItem item) {
        return new Snapshot(item.getProductId(), item.getSku(), item.getProductName(), item.getUnitPrice(),
                item.getQuantity());
    }
}
