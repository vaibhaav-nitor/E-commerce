package com.ecommerce.order;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;

import com.ecommerce.order.ordering.OrderSaga;
import com.ecommerce.platform.testing.IntegrationContainers;
import com.ecommerce.platform.testing.KafkaTestClient;
import com.ecommerce.platform.testing.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import io.restassured.RestAssured;
import io.restassured.config.JsonConfig;
import io.restassured.http.ContentType;
import io.restassured.path.json.config.JsonPathConfig;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestTokens.DecoderConfig.class)
class OrderFlowIT {

    private static final StubProductService PRODUCTS = new StubProductService();
    private static final Duration PATIENCE = Duration.ofSeconds(30);

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        IntegrationContainers.register(registry);
        registry.add("SEED_DATA_LOCATION", () -> "classpath:db/seed");
        registry.add("order-service.product-service-url", PRODUCTS::url);
        // Expiry is driven explicitly through the saga so tests are not timing dependent.
        registry.add("order-service.payment-timeout", () -> "PT1H");
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @MockitoSpyBean OrderSaga saga;

    private UUID userId;
    private String customer;
    private final String admin = TestTokens.admin(UUID.randomUUID());

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.config = RestAssured.config()
                .jsonConfig(JsonConfig.jsonConfig().numberReturnType(JsonPathConfig.NumberReturnType.DOUBLE));
        RestAssured.enableLoggingOfRequestAndResponseIfValidationFails();
        PRODUCTS.setDown(false);
        userId = UUID.randomUUID();
        customer = TestTokens.customer(userId);
    }

    @Test
    void calculatesAndEditsTheCart() {
        String cheap = newSku(10, "10.00");
        String dear = newSku(10, "45.50");

        addToCart(customer, cheap, 2).then().statusCode(201)
                .body("subtotal", equalTo(20.0)).body("shippingFee", equalTo(5.0)).body("total", equalTo(25.0));
        String dearItem = addToCart(customer, dear, 1).then().body("shippingFee", equalTo(0.0))
                .body("total", equalTo(65.5)).body("itemCount", equalTo(3))
                .extract().path("items.find { it.sku == '" + dear + "' }.id");

        authorised(customer).contentType(ContentType.JSON).body(Map.of("quantity", 3))
                .put("/api/v1/cart/items/" + dearItem).then().statusCode(200).body("subtotal", equalTo(156.5));
        authorised(customer).delete("/api/v1/cart/items/" + dearItem).then().statusCode(200)
                .body("items.sku", contains(cheap));
        authorised(customer).delete("/api/v1/cart").then().statusCode(204);
        authorised(customer).get("/api/v1/cart").then().body("items", hasSize(0)).body("total", equalTo(0.0));
    }

    @Test
    void rejectsUnavailableProductsShortStockAndBadInput() {
        String sku = newSku(2, "10.00");
        String retired = newSku(5, "10.00");
        PRODUCTS.put(retired, "10.00", false);

        addToCart(customer, "IT-NOPE-000", 1).then().statusCode(422).body("code", equalTo("PRODUCT_UNAVAILABLE"));
        addToCart(customer, retired, 1).then().statusCode(422).body("code", equalTo("PRODUCT_UNAVAILABLE"));
        addToCart(customer, sku, 3).then().statusCode(409).body("code", equalTo("INSUFFICIENT_STOCK"));
        addToCart(customer, sku, 0).then().statusCode(400);
        checkout(customer, UUID.randomUUID().toString(), "SUCCESS").then().statusCode(422)
                .body("code", equalTo("CART_EMPTY"));
        addToCart(customer, sku, 1).then().statusCode(201);
        authorised(customer).contentType(ContentType.JSON).body(Map.of("shippingAddress", address()))
                .post("/api/v1/checkout").then().statusCode(400);
        authorised(customer).header("Idempotency-Key", "k1").contentType(ContentType.JSON)
                .body(Map.of("shippingAddress", Map.of("recipient", "")))
                .post("/api/v1/checkout").then().statusCode(400).body("code", equalTo("VALIDATION_FAILED"));
        given().get("/api/v1/cart").then().statusCode(401);
        authorised(TestTokens.expired(userId)).get("/api/v1/orders").then().statusCode(401);
        authorised(TestTokens.wrongSignature(userId)).get("/api/v1/orders").then().statusCode(401);
    }

    @Test
    void successfulPaymentConfirmsTheOrderAndCommitsStockOnce() {
        String sku = newSku(5, "30.00");
        addToCart(customer, sku, 2);

        String orderId = checkout(customer, UUID.randomUUID().toString(), "SUCCESS").then().statusCode(201)
                .body("status", equalTo("PENDING_PAYMENT"))
                .body("total", equalTo(60.0))
                .body("items[0].productName", equalTo("Product " + sku))
                .extract().path("id");
        assertStock(sku, 5, 2);
        authorised(customer).get("/api/v1/cart").then().body("items", hasSize(0));

        JsonNode created = awaitEvent("order.events", "OrderCreated", orderId);
        assertThat(created.path("payload").path("amount").decimalValue()).isEqualByComparingTo("60.00");
        assertThat(created.path("payload").path("paymentSimulation").asText()).isEqualTo("SUCCESS");

        // Deliver the same result twice, as an at-least-once broker may.
        UUID eventId = UUID.randomUUID();
        String authorised = KafkaTestClient.envelope(eventId, "PaymentAuthorized",
                Map.of("paymentId", UUID.randomUUID(), "orderId", orderId, "amount", 60.00));
        KafkaTestClient.send("payment.events", orderId, authorised);
        KafkaTestClient.send("payment.events", orderId, authorised);

        awaitStatus(orderId, "CONFIRMED");
        awaitEvent("order.events", "OrderConfirmed", orderId);
        // A later, distinct failure for a confirmed order is ignored.
        sendPaymentFailed(orderId);
        await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertStock(sku, 3, 0);
            assertThat(status(orderId)).isEqualTo("CONFIRMED");
        });
        assertThat(KafkaTestClient.events("order.events", "OrderConfirmed", "orderId", orderId)).hasSize(1);
    }

    @Test
    void failedPaymentCancelsTheOrderAndReleasesStock() {
        String sku = newSku(5, "30.00");
        String orderId = placeOrder(sku, 4);
        assertStock(sku, 5, 4);

        sendPaymentFailed(orderId);

        awaitStatus(orderId, "CANCELLED");
        assertStock(sku, 5, 0);
        awaitEvent("order.events", "OrderCancelled", orderId);
        authorised(customer).get("/api/v1/orders/" + orderId).then()
                .body("cancellationReason", equalTo("PAYMENT_DECLINED"))
                .body("history.toStatus", contains("CREATED", "PENDING_PAYMENT", "CANCELLED"));
    }

    @Test
    void repeatingACheckoutReturnsTheSameOrder() {
        String sku = newSku(10, "20.00");
        addToCart(customer, sku, 1);
        String key = UUID.randomUUID().toString();

        String first = checkout(customer, key, "SUCCESS").then().statusCode(201)
                .header("Idempotent-Replayed", "false").extract().path("id");
        checkout(customer, key, "SUCCESS").then().statusCode(200)
                .header("Idempotent-Replayed", "true").body("id", equalTo(first));
        checkout(customer, key, "FAILURE").then().statusCode(422)
                .body("code", equalTo("IDEMPOTENCY_KEY_REUSED"));

        assertStock(sku, 10, 1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM orders WHERE user_id = ?", Integer.class, userId))
                .isEqualTo(1);
    }

    @Test
    void concurrentSubmissionsOfOneCartCreateOneOrder() throws Exception {
        String sku = newSku(10, "20.00");
        addToCart(customer, sku, 1);

        List<Integer> statuses = inParallel(6, i -> checkout(customer, UUID.randomUUID().toString(), "SUCCESS")
                .statusCode());

        assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
        assertThat(statuses).allMatch(s -> s == 201 || s == 409 || s == 422);
        assertStock(sku, 10, 1);
    }

    @Test
    void concurrentCheckoutsNeverOversell() throws Exception {
        String sku = newSku(3, "20.00");
        List<String> shoppers = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            String token = TestTokens.customer(UUID.randomUUID());
            addToCart(token, sku, 1).then().statusCode(201);
            shoppers.add(token);
        }

        List<Integer> statuses = inParallel(shoppers.size(),
                i -> checkout(shoppers.get(i), UUID.randomUUID().toString(), "SUCCESS").statusCode());

        assertThat(statuses).filteredOn(s -> s == 201).hasSize(3);
        assertThat(statuses).filteredOn(s -> s == 409).hasSize(9);
        assertStock(sku, 3, 3);
    }

    @Test
    void aShortageOnOneLineRollsBackTheWholeOrder() {
        String plentiful = newSku(5, "10.00");
        String scarce = newSku(1, "10.00");
        addToCart(customer, plentiful, 2);
        addToCart(customer, scarce, 1);
        jdbc.update("UPDATE inventory SET quantity_on_hand = 0 WHERE sku = ?", scarce);

        checkout(customer, UUID.randomUUID().toString(), "SUCCESS").then().statusCode(409)
                .body("code", equalTo("INSUFFICIENT_STOCK")).body("details.field", contains(scarce));

        assertStock(plentiful, 5, 0);
        authorised(customer).get("/api/v1/cart").then().body("items", hasSize(2));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM orders WHERE user_id = ?", Integer.class, userId))
                .isZero();
    }

    @Test
    void aPriceChangeMustBeAcceptedBeforeOrdering() {
        String sku = newSku(5, "10.00");
        addToCart(customer, sku, 1);
        PRODUCTS.put(sku, "12.50", true);
        String key = UUID.randomUUID().toString();

        checkout(customer, key, "SUCCESS").then().statusCode(409).body("code", equalTo("PRICE_CHANGED"));
        authorised(customer).get("/api/v1/cart").then().body("items[0].unitPrice", equalTo(12.5));
        // The failed attempt released the key, so the same one can be retried.
        checkout(customer, key, "SUCCESS").then().statusCode(201).body("items[0].unitPrice", equalTo(12.5));
    }

    @Test
    void aCatalogueOutageFailsCleanlyAndIsRetryable() {
        String sku = newSku(5, "10.00");
        addToCart(customer, sku, 1);
        String key = UUID.randomUUID().toString();
        PRODUCTS.setDown(true);

        checkout(customer, key, "SUCCESS").then().statusCode(503)
                .body("code", equalTo("PRODUCT_SERVICE_UNAVAILABLE"));
        assertStock(sku, 5, 0);

        PRODUCTS.setDown(false);
        checkout(customer, key, "SUCCESS").then().statusCode(201);
    }

    @Test
    void customersCancelOnlyTheirOwnOrdersAndStockReturns() {
        String sku = newSku(5, "60.00");
        String orderId = placeOrder(sku, 1);
        sendPaymentAuthorized(orderId, "60.00");
        awaitStatus(orderId, "CONFIRMED");
        assertStock(sku, 4, 0);

        String intruder = TestTokens.customer(UUID.randomUUID());
        authorised(intruder).get("/api/v1/orders/" + orderId).then().statusCode(404);
        cancel(intruder, orderId).then().statusCode(404);
        authorised(intruder).queryParam("all", true).get("/api/v1/orders").then().statusCode(403);
        authorised(intruder).get("/api/v1/orders").then().body("items", hasSize(0));

        cancel(customer, orderId).then().statusCode(200).body("status", equalTo("CANCELLED"));
        cancel(customer, orderId).then().statusCode(200);
        assertStock(sku, 5, 0);
    }

    @Test
    void administratorsDriveFulfilment() {
        String sku = newSku(5, "60.00");
        String orderId = placeOrder(sku, 1);

        advance(admin, orderId, "PROCESSING").then().statusCode(409);
        sendPaymentAuthorized(orderId, "60.00");
        awaitStatus(orderId, "CONFIRMED");
        advance(customer, orderId, "PROCESSING").then().statusCode(403);
        advance(admin, orderId, "CONFIRMED").then().statusCode(422);
        advance(admin, orderId, "PROCESSING").then().statusCode(200);
        cancel(customer, orderId).then().statusCode(409).body("code", equalTo("ORDER_NOT_CANCELLABLE"));
        advance(admin, orderId, "SHIPPED").then().statusCode(200);
        advance(admin, orderId, "DELIVERED").then().statusCode(200);
        authorised(admin).get("/api/v1/orders/stats").then().statusCode(200);
        authorised(customer).get("/api/v1/orders/stats").then().statusCode(403);
    }

    @Test
    void unpaidOrdersExpireAndReleaseStock() {
        String sku = newSku(5, "30.00");
        String orderId = placeOrder(sku, 2);

        assertThat(saga.expire(UUID.fromString(orderId))).isTrue();
        assertThat(saga.expire(UUID.fromString(orderId))).isFalse();

        assertThat(status(orderId)).isEqualTo("CANCELLED");
        assertStock(sku, 5, 0);
    }

    @Test
    void managesInventoryWithRoleChecks() {
        String sku = "IT-INV-" + shortId();
        authorised(customer).contentType(ContentType.JSON).body(Map.of("sku", sku, "quantity", 5))
                .post("/api/v1/inventory").then().statusCode(403);
        authorised(admin).contentType(ContentType.JSON).body(Map.of("sku", sku, "quantity", 5))
                .post("/api/v1/inventory").then().statusCode(201);
        authorised(admin).contentType(ContentType.JSON).body(Map.of("sku", sku, "quantity", 5))
                .post("/api/v1/inventory").then().statusCode(409);
        given().get("/api/v1/inventory/" + sku).then().statusCode(200).body("available", equalTo(5));
        given().get("/api/v1/inventory/IT-UNKNOWN-1").then().statusCode(404);
        given().get("/api/v1/inventory").then().statusCode(401);
        authorised(admin).queryParam("size", 3).get("/api/v1/inventory").then().body("items", hasSize(3));

        PRODUCTS.put(sku, "10.00", true);
        addToCart(customer, sku, 3);
        checkout(customer, UUID.randomUUID().toString(), "SUCCESS").then().statusCode(201);
        authorised(admin).contentType(ContentType.JSON).body(Map.of("quantityOnHand", 2))
                .put("/api/v1/inventory/" + sku).then().statusCode(409)
                .body("code", equalTo("QUANTITY_BELOW_RESERVED"));
    }

    @Test
    void newCatalogueSkusGetAnEmptyInventoryRecord() {
        String sku = "IT-EVT-" + shortId();
        KafkaTestClient.send("product.events", sku, KafkaTestClient.envelope(UUID.randomUUID(), "ProductCreated",
                Map.of("productId", UUID.randomUUID(), "variants", List.of(Map.of("sku", sku)))));

        await().atMost(PATIENCE).untilAsserted(() -> given().get("/api/v1/inventory/" + sku).then()
                .statusCode(200).body("available", equalTo(0)));
    }

    @Test
    void transientFailuresAreRetriedUntilTheEventIsApplied() {
        String sku = newSku(5, "30.00");
        String orderId = placeOrder(sku, 1);
        doThrow(new IllegalStateException("transient"))
                .doThrow(new IllegalStateException("transient"))
                .doCallRealMethod()
                .when(saga).onPaymentFailed(any(), org.mockito.ArgumentMatchers.eq(UUID.fromString(orderId)), any(),
                        any());

        sendPaymentFailed(orderId);

        awaitStatus(orderId, "CANCELLED");
        assertStock(sku, 5, 0);
    }

    @Test
    void eventsThatKeepFailingGoToTheDeadLetterTopic() {
        String sku = newSku(5, "30.00");
        String orderId = placeOrder(sku, 1);
        doThrow(new IllegalStateException("permanent"))
                .when(saga).onPaymentFailed(any(), org.mockito.ArgumentMatchers.eq(UUID.fromString(orderId)), any(),
                        any());

        sendPaymentFailed(orderId);

        await().atMost(PATIENCE).untilAsserted(() -> assertThat(
                KafkaTestClient.readAll("payment.events.DLT", v -> v.contains(orderId))).hasSize(1));
        org.mockito.Mockito.verify(saga, org.mockito.Mockito.times(4))
                .onPaymentFailed(any(), org.mockito.ArgumentMatchers.eq(UUID.fromString(orderId)), any(), any());
    }

    @Test
    void malformedMessagesAreDeadLetteredWithoutBlockingThePartition() {
        String marker = "not-an-event-" + UUID.randomUUID();
        String sku = newSku(5, "30.00");
        String orderId = placeOrder(sku, 1);

        KafkaTestClient.send("payment.events", orderId, marker);
        sendPaymentFailed(orderId);

        await().atMost(PATIENCE).untilAsserted(() -> assertThat(
                KafkaTestClient.readAll("payment.events.DLT", marker::equals)).hasSize(1));
        awaitStatus(orderId, "CANCELLED");
    }

    // --- helpers -----------------------------------------------------------------------------

    private interface IndexedCall {
        int run(int index);
    }

    private static List<Integer> inParallel(int count, IndexedCall call) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(count);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<CompletableFuture<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                int index = i;
                futures.add(CompletableFuture.supplyAsync(() -> {
                    try {
                        start.await();
                    } catch (InterruptedException ex) {
                        throw new IllegalStateException(ex);
                    }
                    return call.run(index);
                }, pool));
            }
            start.countDown();
            List<Integer> results = new ArrayList<>();
            for (CompletableFuture<Integer> future : futures) {
                results.add(future.get());
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private static String shortId() {
        return UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private String newSku(int stock, String price) {
        String sku = "IT-" + shortId();
        jdbc.update("INSERT INTO inventory (sku, quantity_on_hand) VALUES (?, ?)", sku, stock);
        PRODUCTS.put(sku, price, true);
        return sku;
    }

    private static RequestSpecification authorised(String token) {
        return given().header("Authorization", "Bearer " + token);
    }

    private static Response addToCart(String token, String sku, int quantity) {
        return authorised(token).contentType(ContentType.JSON).body(Map.of("sku", sku, "quantity", quantity))
                .post("/api/v1/cart/items");
    }

    private static Map<String, String> address() {
        return Map.of("recipient", "Test Shopper", "line1", "1 Test Street", "city", "Springfield",
                "postalCode", "62701", "country", "US");
    }

    private static Response checkout(String token, String key, String simulation) {
        return authorised(token).header("Idempotency-Key", key).contentType(ContentType.JSON)
                .body(Map.of("shippingAddress", address(), "paymentSimulation", simulation))
                .post("/api/v1/checkout");
    }

    /** The JSON content type matters: REST Assured otherwise labels an empty POST as a form. */
    private static Response cancel(String token, String orderId) {
        return authorised(token).contentType(ContentType.JSON).post("/api/v1/orders/" + orderId + "/cancel");
    }

    private static Response advance(String token, String orderId, String status) {
        return authorised(token).contentType(ContentType.JSON).body(Map.of("status", status))
                .patch("/api/v1/orders/" + orderId + "/status");
    }

    private String placeOrder(String sku, int quantity) {
        addToCart(customer, sku, quantity).then().statusCode(201);
        return checkout(customer, UUID.randomUUID().toString(), "SUCCESS").then().statusCode(201)
                .extract().path("id");
    }

    private static void sendPaymentAuthorized(String orderId, String amount) {
        KafkaTestClient.send("payment.events", orderId, KafkaTestClient.envelope(UUID.randomUUID(),
                "PaymentAuthorized", Map.of("paymentId", UUID.randomUUID(), "orderId", orderId, "amount",
                        new java.math.BigDecimal(amount))));
    }

    private static void sendPaymentFailed(String orderId) {
        KafkaTestClient.send("payment.events", orderId, KafkaTestClient.envelope(UUID.randomUUID(),
                "PaymentFailed", Map.of("paymentId", UUID.randomUUID(), "orderId", orderId, "reason",
                        "PAYMENT_DECLINED")));
    }

    private String status(String orderId) {
        return jdbc.queryForObject("SELECT status FROM orders WHERE id = ?::uuid", String.class, orderId);
    }

    private void awaitStatus(String orderId, String expected) {
        await().atMost(PATIENCE).untilAsserted(() -> assertThat(status(orderId)).isEqualTo(expected));
    }

    private JsonNode awaitEvent(String topic, String type, String orderId) {
        await().atMost(PATIENCE).untilAsserted(() -> assertThat(
                KafkaTestClient.events(topic, type, "orderId", orderId)).isNotEmpty());
        return KafkaTestClient.events(topic, type, "orderId", orderId).get(0);
    }

    private void assertStock(String sku, int onHand, int reserved) {
        assertThat(jdbc.queryForMap(
                "SELECT quantity_on_hand, quantity_reserved FROM inventory WHERE sku = ?", sku))
                .containsEntry("quantity_on_hand", onHand)
                .containsEntry("quantity_reserved", reserved);
    }
}
