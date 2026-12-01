package com.ecommerce.user;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

import com.ecommerce.platform.testing.IntegrationContainers;
import com.ecommerce.platform.testing.KafkaTestClient;
import com.ecommerce.platform.testing.TestTokens;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class UserApiIT {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        IntegrationContainers.register(registry);
        registry.add("SEED_DATA_LOCATION", () -> "classpath:db/seed");
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        RestAssured.port = port;
        RestAssured.enableLoggingOfRequestAndResponseIfValidationFails();
    }

    @Test
    void registersLogsInAndReadsOwnProfile() {
        String email = uniqueEmail();
        String id = register(email).then().statusCode(201)
                .body("email", equalTo(email))
                .body("roles", contains("CUSTOMER"))
                .body("passwordHash", nullValue())
                .extract().path("id");

        String token = login(email, "Passw0rd!");

        authorised(token).get("/api/v1/users/me").then().statusCode(200).body("id", equalTo(id));
        authorised(token).contentType(ContentType.JSON)
                .body(Map.of("firstName", "Changed", "lastName", "Name", "phone", "+15557654321"))
                .put("/api/v1/users/me")
                .then().statusCode(200).body("firstName", equalTo("Changed"));
        assertThat(jdbc.queryForList("SELECT action FROM user_audit_logs WHERE user_id = ?::uuid", String.class, id))
                .contains("REGISTERED", "LOGIN_SUCCEEDED", "PROFILE_UPDATED");
    }

    @Test
    void publishesUserRegisteredThroughTheOutbox() {
        String id = register(uniqueEmail()).then().statusCode(201).extract().path("id");

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
            var events = KafkaTestClient.events("user.events", "UserRegistered", "userId", id);
            assertThat(events).hasSize(1);
            assertThat(events.get(0).path("source").asText()).isEqualTo("user-service");
            assertThat(events.get(0).path("eventVersion").asText()).isEqualTo("1.0");
            assertThat(events.get(0).toString()).doesNotContain("password");
        });
    }

    @Test
    void rejectsDuplicateEmailRegardlessOfCase() {
        String email = uniqueEmail();
        register(email).then().statusCode(201);

        register(email.toUpperCase()).then().statusCode(409).body("code", equalTo("EMAIL_ALREADY_REGISTERED"));
    }

    @Test
    void rejectsInvalidAndMalformedInput() {
        given().contentType(ContentType.JSON)
                .body(Map.of("email", "bad", "password", "x", "firstName", "", "lastName", "L", "phone", "abc"))
                .post("/api/v1/users")
                .then().statusCode(400).body("code", equalTo("VALIDATION_FAILED"))
                .body("details.field", hasItem("email"))
                .body("details.field", hasItem("password"))
                .body("details.field", hasItem("phone"));
        given().contentType(ContentType.JSON).body("{not json").post("/api/v1/users")
                .then().statusCode(400).body("code", equalTo("MALFORMED_REQUEST"));
    }

    @Test
    void rejectsWrongPassword() {
        String email = uniqueEmail();
        register(email).then().statusCode(201);

        given().contentType(ContentType.JSON).body(Map.of("email", email, "password", "WrongPass1"))
                .post("/api/v1/auth/login")
                .then().statusCode(401).body("code", equalTo("INVALID_CREDENTIALS"));
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM user_audit_logs l JOIN users u ON u.id = l.user_id
                WHERE u.email = ? AND l.action = 'LOGIN_FAILED'""", Integer.class, email)).isEqualTo(1);
    }

    @Test
    void rejectsMissingForgedExpiredAndForeignTokens() {
        UUID someone = UUID.randomUUID();
        given().get("/api/v1/users/me").then().statusCode(401).body("code", equalTo("UNAUTHORIZED"));
        authorised("not-a-jwt").get("/api/v1/users/me").then().statusCode(401);
        // Correctly formed tokens signed with a key this service does not trust.
        authorised(TestTokens.wrongSignature(someone)).get("/api/v1/users").then().statusCode(401);
        authorised(TestTokens.expired(someone)).get("/api/v1/users/me").then().statusCode(401);
        authorised(TestTokens.admin(someone)).get("/api/v1/users").then().statusCode(401);
    }

    @Test
    void enforcesRoleAndOwnershipRules() {
        String email = uniqueEmail();
        register(email).then().statusCode(201);
        String customer = login(email, "Passw0rd!");
        String alice = "00000000-0000-0000-0000-0000000000a1";

        authorised(customer).get("/api/v1/users").then().statusCode(403);
        // Another customer's record is indistinguishable from a missing one.
        authorised(customer).get("/api/v1/users/" + alice).then().statusCode(404);
        authorised(customer).contentType(ContentType.JSON).body(Map.of("status", "SUSPENDED"))
                .patch("/api/v1/users/" + alice + "/status").then().statusCode(403);
        authorised(customer).contentType(ContentType.JSON).body(Map.of("roles", new String[] {"ADMIN"}))
                .put("/api/v1/users/" + alice + "/roles").then().statusCode(403);
    }

    @Test
    void seededAdministratorCanSearchSuspendAndLookUpCustomers() {
        String admin = login("admin@example.com", "Admin123!");
        String email = uniqueEmail();
        String id = register(email).then().statusCode(201).extract().path("id");

        authorised(admin).queryParam("size", 2).get("/api/v1/users").then().statusCode(200)
                .body("items", hasSize(2))
                .body("size", equalTo(2))
                .body("totalElements", greaterThanOrEqualTo(4));
        authorised(admin).queryParam("email", email).get("/api/v1/users").then()
                .body("items.id", contains(id));
        authorised(admin).get("/api/v1/users/" + id).then().statusCode(200);
        authorised(admin).get("/api/v1/users/" + UUID.randomUUID()).then().statusCode(404);
        authorised(admin).queryParam("size", 1000).get("/api/v1/users").then().statusCode(400);

        authorised(admin).contentType(ContentType.JSON).body(Map.of("status", "SUSPENDED"))
                .patch("/api/v1/users/" + id + "/status").then().statusCode(200);
        given().contentType(ContentType.JSON).body(Map.of("email", email, "password", "Passw0rd!"))
                .post("/api/v1/auth/login").then().statusCode(403).body("code", equalTo("ACCOUNT_NOT_ACTIVE"));
    }

    @Test
    void seededCustomersCanLogIn() {
        for (String name : new String[] {"alice", "bob", "carol"}) {
            assertThat(login(name + "@example.com", "Customer123!")).isNotBlank();
        }
    }

    @Test
    void managesAddressesWithExactlyOneDefault() {
        String email = uniqueEmail();
        register(email).then().statusCode(201);
        String token = login(email, "Passw0rd!");

        String first = addAddress(token, "Home", false).then().statusCode(201)
                .body("defaultAddress", equalTo(true))
                .extract().path("id");
        String second = addAddress(token, "Work", true).then().statusCode(201).extract().path("id");

        authorised(token).get("/api/v1/users/me/addresses").then()
                .body("id", contains(second, first))
                .body("defaultAddress", contains(true, false));

        Map<String, Object> update = address("Home again", true);
        authorised(token).contentType(ContentType.JSON).body(update)
                .put("/api/v1/users/me/addresses/" + first)
                .then().statusCode(200).body("label", equalTo("Home again")).body("defaultAddress", equalTo(true));

        authorised(token).delete("/api/v1/users/me/addresses/" + first).then().statusCode(204);
        authorised(token).get("/api/v1/users/me/addresses").then()
                .body("id", contains(second)).body("defaultAddress", contains(true));

        // A different customer cannot touch it.
        String intruderEmail = uniqueEmail();
        register(intruderEmail).then().statusCode(201);
        String intruder = login(intruderEmail, "Passw0rd!");
        authorised(intruder).delete("/api/v1/users/me/addresses/" + second).then().statusCode(404);
        authorised(intruder).contentType(ContentType.JSON).body(update)
                .put("/api/v1/users/me/addresses/" + second).then().statusCode(404);
    }

    @Test
    void storesPreferences() {
        String email = uniqueEmail();
        register(email).then().statusCode(201);
        String token = login(email, "Passw0rd!");

        authorised(token).contentType(ContentType.JSON)
                .body(Map.of("language", "en-GB", "currency", "GBP", "marketingEmails", true))
                .put("/api/v1/users/me/preferences").then().statusCode(200);
        authorised(token).get("/api/v1/users/me/preferences").then()
                .body("language", equalTo("en-GB")).body("marketingEmails", equalTo(true));
    }

    @Test
    void exposesOnlyThePublicKeyAndHealth() {
        given().get("/.well-known/jwks.json").then().statusCode(200)
                .body("keys", hasSize(1))
                .body("keys[0].kty", equalTo("RSA"))
                .body("keys[0].d", nullValue())
                .body("keys[0].p", nullValue());
        given().get("/actuator/health/readiness").then().statusCode(200).body("status", equalTo("UP"));
        given().get("/actuator/env").then().statusCode(not(200));
        given().header("X-Correlation-Id", "3f1c0b8e-5a39-4a39-9f55-0c6e8f4b7a11").get("/api/v1/users/me")
                .then().header("X-Correlation-Id", "3f1c0b8e-5a39-4a39-9f55-0c6e8f4b7a11")
                .body("correlationId", equalTo("3f1c0b8e-5a39-4a39-9f55-0c6e8f4b7a11"));
    }

    private static String uniqueEmail() {
        return "it-" + UUID.randomUUID() + "@example.com";
    }

    private static io.restassured.response.Response register(String email) {
        return given().contentType(ContentType.JSON)
                .body(Map.of("email", email, "password", "Passw0rd!", "firstName", "Ivy", "lastName", "Test"))
                .post("/api/v1/users");
    }

    private static String login(String email, String password) {
        return given().contentType(ContentType.JSON).body(Map.of("email", email, "password", password))
                .post("/api/v1/auth/login").then().statusCode(200).extract().path("accessToken");
    }

    private static RequestSpecification authorised(String token) {
        return given().header("Authorization", "Bearer " + token);
    }

    private static Map<String, Object> address(String label, boolean isDefault) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("label", label);
        body.put("recipient", "Ivy Test");
        body.put("line1", "1 Test Street");
        body.put("city", "Springfield");
        body.put("postalCode", "62701");
        body.put("country", "US");
        body.put("defaultAddress", isDefault);
        return body;
    }

    private static io.restassured.response.Response addAddress(String token, String label, boolean isDefault) {
        return authorised(token).contentType(ContentType.JSON).body(address(label, isDefault))
                .post("/api/v1/users/me/addresses");
    }
}
