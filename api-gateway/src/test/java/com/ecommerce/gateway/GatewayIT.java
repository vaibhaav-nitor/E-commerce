package com.ecommerce.gateway;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import io.restassured.RestAssured;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/** The gateway against a stub backend and a real Redis. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayIT {

    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:7.4.12-alpine")).withExposedPorts(6379);
    private static final RSAKey KEY;
    private static final HttpServer BACKEND;

    static {
        REDIS.start();
        try {
            KEY = new RSAKeyGenerator(2048).keyID("gateway-test").generate();
            BACKEND = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (JOSEException | IOException ex) {
            throw new IllegalStateException(ex);
        }
        BACKEND.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String body = path.equals("/jwks")
                    ? new JWKSet(KEY.toPublicJWK()).toString()
                    : "{\"path\":\"" + path + "\"}";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            String correlation = exchange.getRequestHeaders().getFirst("X-Correlation-Id");
            if (correlation != null) {
                exchange.getResponseHeaders().set("X-Correlation-Id", correlation);
            }
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        BACKEND.start();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        String backend = "http://127.0.0.1:" + BACKEND.getAddress().getPort();
        registry.add("USER_SERVICE_URL", () -> backend);
        registry.add("PRODUCT_SERVICE_URL", () -> backend);
        registry.add("ORDER_SERVICE_URL", () -> backend);
        // Nothing listens here: simulates a service that is down.
        registry.add("PAYMENT_SERVICE_URL", () -> "http://127.0.0.1:1");
        registry.add("gateway.jwt.jwk-set-uri", () -> backend + "/jwks");
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.data.redis.password", () -> "");
        registry.add("GATEWAY_LOGIN_RATE", () -> "1");
        registry.add("GATEWAY_LOGIN_BURST", () -> "3");
    }

    @AfterAll
    static void stopBackend() {
        BACKEND.stop(0);
    }

    @LocalServerPort int port;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
    }

    @Test
    void routesPublicRequestsToTheBackend() {
        for (String path : new String[] {"/api/v1/products", "/api/v1/categories", "/api/v1/brands",
                "/api/v1/inventory/ABC-1"}) {
            given().get(path).then().statusCode(200).body("path", equalTo(path));
        }
    }

    @Test
    void requiresAValidTokenForProtectedRoutes() throws JOSEException {
        given().get("/api/v1/orders").then().statusCode(401).body("code", equalTo("UNAUTHORIZED"))
                .body("correlationId", notNullValue());
        given().header("Authorization", "Bearer rubbish").get("/api/v1/orders").then().statusCode(401);
        given().header("Authorization", "Bearer " + token("someone-else")).get("/api/v1/orders")
                .then().statusCode(401);

        String valid = token("ecommerce-user-service");
        for (String path : new String[] {"/api/v1/users/me", "/api/v1/cart", "/api/v1/checkout", "/api/v1/orders",
                "/api/v1/inventory"}) {
            given().header("Authorization", "Bearer " + valid).get(path).then().statusCode(200)
                    .body("path", equalTo(path));
        }
    }

    @Test
    void propagatesOneCorrelationId() {
        String id = UUID.randomUUID().toString();
        List<String> echoed = given().header("X-Correlation-Id", id).get("/api/v1/products")
                .then().statusCode(200).extract().headers().getValues("X-Correlation-Id");
        assertThat(echoed).containsExactly(id);

        String generated = given().header("X-Correlation-Id", "not-a-uuid").get("/api/v1/products")
                .header("X-Correlation-Id");
        assertThat(UUID.fromString(generated)).isNotNull();
    }

    @Test
    void answersCorsPreflightForAllowedOriginsOnly() {
        given().header("Origin", "http://localhost:5173").header("Access-Control-Request-Method", "POST")
                .options("/api/v1/checkout").then().statusCode(200)
                .header("Access-Control-Allow-Origin", "http://localhost:5173");
        given().header("Origin", "http://evil.example").header("Access-Control-Request-Method", "POST")
                .options("/api/v1/checkout").then().statusCode(403);
    }

    @Test
    void rateLimitsCredentialEndpoints() {
        List<Integer> statuses = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            statuses.add(given().body("{}").post("/api/v1/auth/login").statusCode());
        }
        assertThat(statuses).contains(200, 429);
    }

    @Test
    void reportsAnUnreachableServiceAs503() throws JOSEException {
        given().header("Authorization", "Bearer " + token("ecommerce-user-service"))
                .get("/api/v1/payments").then().statusCode(503).body("code", equalTo("SERVICE_UNAVAILABLE"));
    }

    @Test
    void exposesHealthButNoRouteToBackendInternals() {
        given().get("/actuator/health/readiness").then().statusCode(200);
        given().get("/.well-known/jwks.json").then().statusCode(401);
    }

    private static String token(String issuer) throws JOSEException {
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(KEY.getKeyID()).build(),
                new JWTClaimsSet.Builder().subject(UUID.randomUUID().toString()).issuer(issuer)
                        .expirationTime(Date.from(Instant.now().plusSeconds(300))).build());
        jwt.sign(new RSASSASigner(KEY));
        return jwt.serialize();
    }
}
