package com.ecommerce.payment.webhook;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ecommerce.platform.web.ApiException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class WebhookSignaturesTest {

    private static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");
    private final WebhookSignatures signatures = at(NOW, "secret-number-one-long");

    @Test
    void acceptsItsOwnSignature() {
        String header = signatures.sign("{\"a\":1}");

        assertThatCode(() -> signatures.verify(header, "{\"a\":1}")).doesNotThrowAnyException();
    }

    @Test
    void rejectsATamperedBody() {
        String header = signatures.sign("{\"amount\":1}");

        assertThatThrownBy(() -> signatures.verify(header, "{\"amount\":9}")).isInstanceOf(ApiException.class);
    }

    @Test
    void rejectsAnotherSecret() {
        String header = at(NOW, "secret-number-two-long").sign("body");

        assertThatThrownBy(() -> signatures.verify(header, "body")).isInstanceOf(ApiException.class);
    }

    @Test
    void rejectsAReplayOutsideTheTolerance() {
        String header = at(NOW.minus(Duration.ofMinutes(6)), "secret-number-one-long").sign("body");

        assertThatThrownBy(() -> signatures.verify(header, "body")).hasMessageContaining("expired");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"v1=abc", "t=abc,v1=abc", "t=1", "garbage"})
    void rejectsMissingOrMalformedHeaders(String header) {
        assertThatThrownBy(() -> signatures.verify(header, "body")).isInstanceOf(ApiException.class);
    }

    private static WebhookSignatures at(Instant instant, String secret) {
        return new WebhookSignatures(secret, Duration.ofMinutes(5), Clock.fixed(instant, ZoneOffset.UTC));
    }
}
