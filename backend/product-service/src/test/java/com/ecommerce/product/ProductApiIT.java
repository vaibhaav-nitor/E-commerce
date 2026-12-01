package com.ecommerce.product;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;

import com.ecommerce.platform.testing.IntegrationContainers;
import com.ecommerce.platform.testing.KafkaTestClient;
import com.ecommerce.platform.testing.TestTokens;
import io.restassured.RestAssured;
import io.restassured.config.JsonConfig;
import io.restassured.http.ContentType;
import io.restassured.path.json.config.JsonPathConfig;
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
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestTokens.DecoderConfig.class)
class ProductApiIT {

    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7.4.12-alpine")).withExposedPorts(6379);
    private static final String ELECTRONICS = "20000000-0000-0000-0000-000000000001";

    static {
        REDIS.start();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        IntegrationContainers.register(registry);
        registry.add("SEED_DATA_LOCATION", () -> "classpath:db/seed");
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.data.redis.password", () -> "");
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired StringRedisTemplate redis;

    private final String admin = TestTokens.admin(UUID.randomUUID());
    private final String customer = TestTokens.customer(UUID.randomUUID());

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.config = RestAssured.config()
                .jsonConfig(JsonConfig.jsonConfig().numberReturnType(JsonPathConfig.NumberReturnType.DOUBLE));
        RestAssured.enableLoggingOfRequestAndResponseIfValidationFails();
    }

    @Test
    void loadsSeedCatalogue() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM categories", Integer.class)).isGreaterThanOrEqualTo(5);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM products", Integer.class)).isGreaterThanOrEqualTo(20);
        given().get("/api/v1/categories").then().statusCode(200).body("size()", greaterThanOrEqualTo(5));
        given().get("/api/v1/brands").then().statusCode(200).body("size()", greaterThanOrEqualTo(5));
    }

    @Test
    void paginatesFiltersAndSortsForAnonymousShoppers() {
        given().queryParam("size", 5).queryParam("page", 1).get("/api/v1/products").then().statusCode(200)
                .body("items", hasSize(5))
                .body("page", equalTo(1))
                .body("totalElements", greaterThanOrEqualTo(25));

        List<Double> prices = given().queryParam("category", "books").queryParam("minPrice", 30)
                .queryParam("maxPrice", 45).queryParam("sort", "price,asc")
                .get("/api/v1/products").then().statusCode(200)
                .extract().path("items.minPrice");
        assertThat(prices).isNotEmpty().isSorted().allSatisfy(p -> assertThat(p).isBetween(30.0, 45.0));

        given().queryParam("q", "headphone").get("/api/v1/products/search").then().statusCode(200)
                .body("items.defaultSku", contains("ELEC-HEADPHONE-001"));
        // Wildcards in user input are literals.
        given().queryParam("q", "%").get("/api/v1/products/search").then().body("items", hasSize(0));
    }

    @Test
    void rejectsBadQueryParameters() {
        given().queryParam("sort", "passwordHash").get("/api/v1/products").then().statusCode(400);
        given().queryParam("size", 0).get("/api/v1/products").then().statusCode(400);
        given().queryParam("minPrice", 10).queryParam("maxPrice", 5).get("/api/v1/products").then().statusCode(400);
        given().queryParam("minPrice", "cheap").get("/api/v1/products").then().statusCode(400);
        given().get("/api/v1/products/search").then().statusCode(400);
        given().get("/api/v1/products/not-a-uuid").then().statusCode(400);
        given().get("/api/v1/products/" + UUID.randomUUID()).then().statusCode(404).body("code", equalTo("NOT_FOUND"));
    }

    @Test
    void hidesDraftsFromEveryoneExceptAdministrators() {
        String draft = "10000000-0000-0000-0000-000000000026";
        given().get("/api/v1/products/" + draft).then().statusCode(404);
        authorised(customer).get("/api/v1/products/" + draft).then().statusCode(404);
        authorised(admin).get("/api/v1/products/" + draft).then().statusCode(200);
        given().queryParam("status", "DRAFT").get("/api/v1/products").then()
                .body("items.findAll { it.status != 'PUBLISHED' }", hasSize(0));
        authorised(admin).queryParam("status", "DRAFT").get("/api/v1/products").then()
                .body("totalElements", greaterThanOrEqualTo(1));
        given().get("/api/v1/products/sku/ELEC-DRAFT-001").then().statusCode(404);
        given().get("/api/v1/products/sku/BOOK-ARCHIVED-001").then().statusCode(200)
                .body("purchasable", equalTo(false));
    }

    @Test
    void onlyAdministratorsMayWrite() {
        Map<String, Object> body = product("SKU-DENIED-1", 10.00);
        given().contentType(ContentType.JSON).body(body).post("/api/v1/products").then().statusCode(401);
        authorised(customer).contentType(ContentType.JSON).body(body).post("/api/v1/products").then().statusCode(403);
        authorised(customer).delete("/api/v1/products/" + UUID.randomUUID()).then().statusCode(403);
        authorised(customer).contentType(ContentType.JSON).body(Map.of("name", "X")).post("/api/v1/categories")
                .then().statusCode(403);
        authorised(TestTokens.wrongSignature(UUID.randomUUID())).contentType(ContentType.JSON).body(body)
                .post("/api/v1/products").then().statusCode(401);
        authorised(TestTokens.wrongIssuer(UUID.randomUUID())).contentType(ContentType.JSON).body(body)
                .post("/api/v1/products").then().statusCode(401);
    }

    @Test
    void createsPublishesUpdatesAndArchivesWithCacheEviction() {
        String sku = uniqueSku();
        String id = authorised(admin).contentType(ContentType.JSON).body(product(sku, 15.50))
                .post("/api/v1/products").then().statusCode(201)
                .body("status", equalTo("DRAFT"))
                .body("minPrice", equalTo(15.5))
                .extract().path("id");
        given().get("/api/v1/products/" + id).then().statusCode(404);

        authorised(admin).patch("/api/v1/products/" + id + "/publish").then().statusCode(200)
                .body("status", equalTo("PUBLISHED"));

        // Reads populate Redis...
        given().get("/api/v1/products/" + id).then().statusCode(200).body("variants[0].price", equalTo(15.5));
        given().get("/api/v1/products/sku/" + sku).then().statusCode(200).body("purchasable", equalTo(true));
        assertThat(redis.hasKey("product-service::v1::products::" + id)).isTrue();

        // ...and an update must be visible immediately.
        authorised(admin).contentType(ContentType.JSON).body(product(sku, 18.25))
                .put("/api/v1/products/" + id).then().statusCode(200).body("minPrice", equalTo(18.25));
        given().get("/api/v1/products/" + id).then().body("variants[0].price", equalTo(18.25));
        given().get("/api/v1/products/sku/" + sku).then().body("price", equalTo(18.25));
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM product_prices p JOIN product_variants v ON v.id = p.variant_id
                WHERE v.sku = ?""", Integer.class, sku)).isEqualTo(2);

        authorised(admin).delete("/api/v1/products/" + id).then().statusCode(204);
        given().get("/api/v1/products/" + id).then().statusCode(404);
        given().get("/api/v1/products/sku/" + sku).then().body("purchasable", equalTo(false));

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            assertThat(KafkaTestClient.events("product.events", "ProductCreated", "productId", id)).hasSize(1);
            assertThat(KafkaTestClient.events("product.events", "ProductUpdated", "productId", id)).hasSize(3);
        });
    }

    @Test
    void enforcesUniqueSkusAndValidatesInput() {
        authorised(admin).contentType(ContentType.JSON).body(product("ELEC-HEADPHONE-001", 5.00))
                .post("/api/v1/products").then().statusCode(409).body("code", equalTo("DUPLICATE_SKU"));
        authorised(admin).contentType(ContentType.JSON).body(product("bad sku", -1.00))
                .post("/api/v1/products").then().statusCode(400).body("code", equalTo("VALIDATION_FAILED"));
        authorised(admin).contentType(ContentType.JSON)
                .body(Map.of("name", "No variants", "description", "x", "categoryId", ELECTRONICS, "variants",
                        List.of()))
                .post("/api/v1/products").then().statusCode(400);
    }

    @Test
    void managesCategories() {
        String name = "Category " + UUID.randomUUID();
        String id = authorised(admin).contentType(ContentType.JSON).body(Map.of("name", name))
                .post("/api/v1/categories").then().statusCode(201)
                .body("slug", startsWith("category-")).extract().path("id");
        authorised(admin).contentType(ContentType.JSON).body(Map.of("name", name.toUpperCase()))
                .post("/api/v1/categories").then().statusCode(409);
        authorised(admin).delete("/api/v1/categories/" + id).then().statusCode(204);
        authorised(admin).delete("/api/v1/categories/" + ELECTRONICS).then().statusCode(409)
                .body("code", equalTo("CATEGORY_IN_USE"));
    }

    @Test
    void readsKeepWorkingWhenRedisIsUnavailable() {
        String id = "10000000-0000-0000-0000-000000000007";
        REDIS.getDockerClient().pauseContainerCmd(REDIS.getContainerId()).exec();
        try {
            given().get("/api/v1/products/" + id).then().statusCode(200).body("name", equalTo(
                    "Testing Distributed Systems"));
        } finally {
            REDIS.getDockerClient().unpauseContainerCmd(REDIS.getContainerId()).exec();
        }
    }

    private static RequestSpecification authorised(String token) {
        return given().header("Authorization", "Bearer " + token);
    }

    private static String uniqueSku() {
        return "IT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private static Map<String, Object> product(String sku, double price) {
        return Map.of(
                "name", "Integration product " + sku,
                "description", "Created by an integration test",
                "categoryId", ELECTRONICS,
                "specifications", Map.of("colour", "blue"),
                "variants", List.of(Map.of("sku", sku, "name", "Standard", "price", price)),
                "images", List.of(Map.of("url", "/images/products/electronics.svg", "altText", "x")));
    }
}
