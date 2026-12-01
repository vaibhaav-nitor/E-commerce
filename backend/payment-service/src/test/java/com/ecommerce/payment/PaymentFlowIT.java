package com.ecommerce.payment;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;

import com.ecommerce.payment.webhook.WebhookSignatures;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestTokens.DecoderConfig.class)
class PaymentFlowIT {

    private static final Duration PATIENCE = Duration.ofSeconds(30);

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        IntegrationContainers.register(registry);
        registry.add("SEED_DATA_LOCATION", () -> "classpath:db/seed");
        registry.add("payment-service.mock-timeout-delay", () -> "PT0.05S");
        registry.add("payment-service.gateway-retry-delay", () -> "PT0.05S");
        registry.add("payment-service.mock-callback-delay", () -> "PT0.2S");
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired WebhookSignatures signatures;

    private final UUID userId = UUID.randomUUID();
    private final String customer = TestTokens.customer(userId);
    private final String admin = TestTokens.admin(UUID.randomUUID());

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.config = RestAssured.config()
                .jsonConfig(JsonConfig.jsonConfig().numberReturnType(JsonPathConfig.NumberReturnType.DOUBLE));
        RestAssured.enableLoggingOfRequestAndResponseIfValidationFails();
    }

    @Test
    void authorisesAnOrderAndPublishesTheResult() {
        UUID orderId = UUID.randomUUID();

        orderCreated(UUID.randomUUID(), orderId, "SUCCESS");

        JsonNode event = awaitEvent("PaymentAuthorized", orderId);
        assertThat(event.path("payload").path("amount").decimalValue()).isEqualByComparingTo("75.00");
        assertThat(event.path("source").asText()).isEqualTo("payment-service");
        assertThat(paymentStatus(orderId)).isEqualTo("AUTHORIZED");
    }

    @Test
    void declinedPaymentsPublishPaymentFailed() {
        UUID orderId = UUID.randomUUID();

        orderCreated(UUID.randomUUID(), orderId, "FAILURE");

        assertThat(awaitEvent("PaymentFailed", orderId).path("payload").path("reason").asText())
                .isEqualTo("PAYMENT_DECLINED");
        assertThat(paymentStatus(orderId)).isEqualTo("FAILED");
    }

    @Test
    void gatewayTimeoutsAreRetriedThenFailThePayment() {
        UUID orderId = UUID.randomUUID();

        orderCreated(UUID.randomUUID(), orderId, "TIMEOUT");

        assertThat(awaitEvent("PaymentFailed", orderId).path("payload").path("reason").asText())
                .isEqualTo("GATEWAY_TIMEOUT");
        assertThat(jdbc.queryForList("""
                SELECT a.outcome FROM payment_attempts a JOIN payments p ON p.id = a.payment_id
                WHERE p.order_id = ? ORDER BY attempt_number""", String.class, orderId))
                .containsExactly("TIMEOUT", "TIMEOUT", "TIMEOUT");
    }

    @Test
    void duplicateAndRepeatedOrderEventsNeverCreateASecondCharge() {
        UUID orderId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();

        orderCreated(eventId, orderId, "SUCCESS");
        orderCreated(eventId, orderId, "SUCCESS");
        // The same order under a different event id is also harmless.
        orderCreated(UUID.randomUUID(), orderId, "SUCCESS");

        awaitEvent("PaymentAuthorized", orderId);
        assertNoFurtherEvents("PaymentAuthorized", orderId, 1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM payments WHERE order_id = ?", Integer.class, orderId))
                .isEqualTo(1);
    }

    @Test
    void redeliveryResumesAPaymentInterruptedBeforeTheGatewayCall() {
        UUID orderId = UUID.randomUUID();
        // What a crash right after the first transaction leaves behind.
        jdbc.update("""
                INSERT INTO payments (id, order_id, user_id, amount, currency, status, simulation, created_at,
                                      updated_at)
                VALUES (?, ?, ?, 75.00, 'USD', 'INITIATED', 'SUCCESS', now(), now())""",
                UUID.randomUUID(), orderId, userId);

        orderCreated(UUID.randomUUID(), orderId, "SUCCESS");

        awaitEvent("PaymentAuthorized", orderId);
        assertThat(paymentStatus(orderId)).isEqualTo("AUTHORIZED");
    }

    @Test
    void duplicateGatewayCallbacksPublishOneEvent() {
        UUID orderId = UUID.randomUUID();

        orderCreated(UUID.randomUUID(), orderId, "DUPLICATE_CALLBACK");

        awaitEvent("PaymentAuthorized", orderId);
        assertNoFurtherEvents("PaymentAuthorized", orderId, 1);
        assertThat(jdbc.queryForList("""
                SELECT w.result FROM payment_webhook_events w JOIN payments p ON p.id = w.payment_id
                WHERE p.order_id = ?""", String.class, orderId)).containsExactly("PROCESSED");
    }

    @Test
    void pendingPaymentsAreResolvedBySignedWebhooksOnly() {
        UUID orderId = UUID.randomUUID();
        orderCreated(UUID.randomUUID(), orderId, "PENDING");
        await().atMost(PATIENCE).untilAsserted(() -> assertThat(paymentStatus(orderId)).isEqualTo("PENDING"));
        String paymentId = paymentId(orderId);
        String body = """
                {"eventId":"evt_%s","type":"payment.authorized","paymentId":"%s"}"""
                .formatted(UUID.randomUUID(), paymentId);

        webhook(null, body).then().statusCode(401).body("code", equalTo("INVALID_SIGNATURE"));
        webhook("t=1,v1=00", body).then().statusCode(401);
        webhook(signatures.sign(body + " "), body).then().statusCode(401);
        assertThat(paymentStatus(orderId)).isEqualTo("PENDING");

        webhook(signatures.sign(body), body).then().statusCode(200).body("result", equalTo("PROCESSED"));
        webhook(signatures.sign(body), body).then().statusCode(200).body("result", equalTo("DUPLICATE"));

        awaitEvent("PaymentAuthorized", orderId);
        assertNoFurtherEvents("PaymentAuthorized", orderId, 1);
        // A new provider event cannot overturn a resolved payment.
        authorised(admin).contentType(ContentType.JSON).body(Map.of("outcome", "FAILURE"))
                .post("/api/v1/payments/" + paymentId + "/simulate-callback")
                .then().statusCode(200).body("deliveries", contains("IGNORED"));
        assertThat(paymentStatus(orderId)).isEqualTo("AUTHORIZED");
    }

    @Test
    void adminCallbackSimulationShowsDuplicateHandling() {
        UUID orderId = UUID.randomUUID();
        orderCreated(UUID.randomUUID(), orderId, "PENDING");
        await().atMost(PATIENCE).untilAsserted(() -> assertThat(paymentStatus(orderId)).isEqualTo("PENDING"));
        String path = "/api/v1/payments/" + paymentId(orderId) + "/simulate-callback";

        authorised(customer).contentType(ContentType.JSON).body(Map.of("outcome", "SUCCESS")).post(path)
                .then().statusCode(403);
        authorised(admin).contentType(ContentType.JSON).body(Map.of("outcome", "FAILURE", "deliveries", 3))
                .post(path).then().statusCode(200)
                .body("deliveries", contains("PROCESSED", "DUPLICATE", "DUPLICATE"));
        awaitEvent("PaymentFailed", orderId);
    }

    @Test
    void cancellingAnOrderVoidsAnAuthorisation() {
        UUID orderId = UUID.randomUUID();
        orderCreated(UUID.randomUUID(), orderId, "SUCCESS");
        awaitEvent("PaymentAuthorized", orderId);

        orderCancelled(orderId);

        await().atMost(PATIENCE).untilAsserted(() -> assertThat(paymentStatus(orderId)).isEqualTo("VOIDED"));
    }

    @Test
    void cancellingACapturedOrderRefundsItOnce() {
        UUID orderId = UUID.randomUUID();
        orderCreated(UUID.randomUUID(), orderId, "SUCCESS");
        awaitEvent("PaymentAuthorized", orderId);
        capture(paymentId(orderId)).then().statusCode(200).body("status", equalTo("CAPTURED"));

        orderCancelled(orderId);
        orderCancelled(orderId);

        await().atMost(PATIENCE).untilAsserted(() -> assertThat(paymentStatus(orderId)).isEqualTo("REFUNDED"));
        awaitEvent("RefundCompleted", orderId);
        assertNoFurtherEvents("RefundCompleted", orderId, 1);
    }

    @Test
    void aCancellationWithoutAPaymentBlocksALaterCharge() {
        UUID orderId = UUID.randomUUID();

        orderCancelled(orderId);
        orderCreated(UUID.randomUUID(), orderId, "SUCCESS");

        await().atMost(PATIENCE).untilAsserted(() -> assertThat(paymentStatus(orderId)).isEqualTo("VOIDED"));
        assertNoFurtherEvents("PaymentAuthorized", orderId, 0);
    }

    @Test
    void capturesAndRefundsWithIdempotencyAndLimits() {
        UUID orderId = UUID.randomUUID();
        orderCreated(UUID.randomUUID(), orderId, "SUCCESS");
        awaitEvent("PaymentAuthorized", orderId);
        String paymentId = paymentId(orderId);

        refund(paymentId, "early", 10.00, "SUCCESS").then().statusCode(409)
                .body("code", equalTo("PAYMENT_NOT_REFUNDABLE"));
        capture(paymentId).then().statusCode(200);
        capture(paymentId).then().statusCode(200).body("status", equalTo("CAPTURED"));

        refund(paymentId, "declined", 10.00, "FAILURE").then().statusCode(201).body("status", equalTo("FAILED"));
        String first = refund(paymentId, "part-1", 25.00, "SUCCESS").then().statusCode(201)
                .body("status", equalTo("COMPLETED")).extract().path("id");
        refund(paymentId, "part-1", 25.00, "SUCCESS").then().statusCode(200).body("id", equalTo(first));
        refund(paymentId, "part-1", 26.00, "SUCCESS").then().statusCode(422);
        refund(paymentId, "too-much", 50.01, "SUCCESS").then().statusCode(422)
                .body("code", equalTo("REFUND_EXCEEDS_PAYMENT"));
        refund(paymentId, "rest", 50.00, "SUCCESS").then().statusCode(201);

        authorised(customer).get("/api/v1/payments/" + paymentId).then().statusCode(200)
                .body("status", equalTo("REFUNDED")).body("refundedAmount", equalTo(75.0));
        authorised(customer).get("/api/v1/payments/" + paymentId + "/refunds").then().body("", hasSize(3));
        await().atMost(PATIENCE).untilAsserted(() -> assertThat(
                KafkaTestClient.events("payment.events", "RefundCompleted", "orderId", orderId.toString()))
                .hasSize(2));
    }

    @Test
    void manualInitiationIsAdminOnlyIdempotentAndOncePerOrder() {
        UUID orderId = UUID.randomUUID();
        Map<String, Object> body = Map.of("orderId", orderId, "userId", userId, "amount", 12.34, "currency", "USD");
        String key = UUID.randomUUID().toString();

        initiate(customer, key, body).then().statusCode(403);
        String id = initiate(admin, key, body).then().statusCode(201).body("status", equalTo("AUTHORIZED"))
                .extract().path("id");
        initiate(admin, key, body).then().statusCode(200).body("id", equalTo(id));
        initiate(admin, UUID.randomUUID().toString(), body).then().statusCode(409)
                .body("code", equalTo("DUPLICATE_PAYMENT"));
        initiate(admin, UUID.randomUUID().toString(),
                Map.of("orderId", UUID.randomUUID(), "userId", userId, "amount", -1, "currency", "EUR"))
                .then().statusCode(400);
        authorised(admin).contentType(ContentType.JSON).body(body).post("/api/v1/payments").then().statusCode(400);
    }

    @Test
    void customersSeeOnlyTheirOwnPaymentsAndNoCardDataExists() {
        UUID orderId = UUID.randomUUID();
        orderCreated(UUID.randomUUID(), orderId, "SUCCESS");
        awaitEvent("PaymentAuthorized", orderId);
        String paymentId = paymentId(orderId);

        given().get("/api/v1/payments/" + paymentId).then().statusCode(401);
        authorised(TestTokens.customer(UUID.randomUUID())).get("/api/v1/payments/" + paymentId)
                .then().statusCode(404);
        authorised(customer).queryParam("orderId", orderId).get("/api/v1/payments").then()
                .body("items.id", contains(paymentId)).body("items[0].cardNumber", nullValue());
        authorised(customer).queryParam("all", true).get("/api/v1/payments").then().statusCode(403);
        authorised(customer).post("/api/v1/payments/" + paymentId + "/capture").then().statusCode(403);
        authorised(admin).get("/api/v1/payments/" + UUID.randomUUID()).then().statusCode(404);
        assertThat(jdbc.queryForList("""
                SELECT column_name FROM information_schema.columns
                WHERE table_schema = 'public' AND column_name ~* '(card|cvv|cvc|pan|iban)'""", String.class))
                .isEmpty();
    }

    // --- helpers -----------------------------------------------------------------------------

    private void orderCreated(UUID eventId, UUID orderId, String simulation) {
        KafkaTestClient.send("order.events", orderId.toString(), KafkaTestClient.envelope(eventId, "OrderCreated",
                Map.of("orderId", orderId, "userId", userId, "amount", new java.math.BigDecimal("75.00"),
                        "currency", "USD", "paymentSimulation", simulation, "items", List.of())));
    }

    private void orderCancelled(UUID orderId) {
        KafkaTestClient.send("order.events", orderId.toString(), KafkaTestClient.envelope(UUID.randomUUID(),
                "OrderCancelled", Map.of("orderId", orderId, "userId", userId, "amount",
                        new java.math.BigDecimal("75.00"), "currency", "USD", "reason", "TEST")));
    }

    private static JsonNode awaitEvent(String type, UUID orderId) {
        await().atMost(PATIENCE).untilAsserted(() -> assertThat(
                KafkaTestClient.events("payment.events", type, "orderId", orderId.toString())).isNotEmpty());
        return KafkaTestClient.events("payment.events", type, "orderId", orderId.toString()).get(0);
    }

    private static void assertNoFurtherEvents(String type, UUID orderId, int expected) {
        await().during(Duration.ofSeconds(3)).atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertThat(
                KafkaTestClient.events("payment.events", type, "orderId", orderId.toString())).hasSize(expected));
    }

    private String paymentStatus(UUID orderId) {
        return jdbc.query("SELECT status FROM payments WHERE order_id = ?",
                rs -> rs.next() ? rs.getString(1) : null, orderId);
    }

    private String paymentId(UUID orderId) {
        return jdbc.queryForObject("SELECT id::text FROM payments WHERE order_id = ?", String.class, orderId);
    }

    private static RequestSpecification authorised(String token) {
        return given().header("Authorization", "Bearer " + token);
    }

    private static Response webhook(String signature, String body) {
        RequestSpecification request = given().contentType(ContentType.JSON).body(body);
        if (signature != null) {
            request.header(WebhookSignatures.HEADER, signature);
        }
        return request.post("/api/v1/payments/webhooks/mock");
    }

    private Response capture(String paymentId) {
        return authorised(admin).post("/api/v1/payments/" + paymentId + "/capture");
    }

    private Response refund(String paymentId, String key, double amount, String simulation) {
        return authorised(admin).header("Idempotency-Key", key).contentType(ContentType.JSON)
                .body(Map.of("amount", amount, "reason", "test", "simulation", simulation))
                .post("/api/v1/payments/" + paymentId + "/refunds");
    }

    private static Response initiate(String token, String key, Map<String, Object> body) {
        return authorised(token).header("Idempotency-Key", key).contentType(ContentType.JSON).body(body)
                .post("/api/v1/payments");
    }
}
