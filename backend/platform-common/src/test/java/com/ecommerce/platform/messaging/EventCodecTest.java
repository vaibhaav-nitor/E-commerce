package com.ecommerce.platform.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class EventCodecTest {

    private final EventCodec codec = new EventCodec(new ObjectMapper().registerModule(new JavaTimeModule()));

    record Amount(BigDecimal amount) {
    }

    @Test
    void roundTripsAnEnvelopeWithoutLosingMoneyPrecision() {
        EventEnvelope original = new EventEnvelope(UUID.randomUUID(), "OrderCreated", "1.0", "order-service",
                Instant.parse("2026-01-02T03:04:05Z"), UUID.randomUUID(),
                codec.toTree(new Amount(new BigDecimal("1234567.89"))));

        EventEnvelope decoded = codec.decode(codec.encode(original));

        assertThat(decoded.eventId()).isEqualTo(original.eventId());
        assertThat(decoded.correlationId()).isEqualTo(original.correlationId());
        assertThat(codec.payload(decoded, Amount.class).amount()).isEqualByComparingTo("1234567.89");
    }

    @Test
    void ignoresUnknownPayloadFieldsSoProducersCanEvolve() {
        EventEnvelope event = codec.decode("""
                {"eventId":"%s","eventType":"X","eventVersion":"1.3","correlationId":"%s",
                 "payload":{"amount":5.50,"addedLater":true},"alsoNew":1}"""
                .formatted(UUID.randomUUID(), UUID.randomUUID()));

        assertThat(codec.payload(event, Amount.class).amount()).isEqualByComparingTo("5.50");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "not json",
        "null",
        "{}",
        "{\"eventType\":\"X\",\"payload\":{}}",
        "{\"eventId\":\"nope\",\"eventType\":\"X\",\"payload\":{}}",
        "{\"eventId\":\"3f1c0b8e-5a39-4a39-9f55-0c6e8f4b7a11\",\"eventType\":\"X\",\"eventVersion\":\"2.0\","
                + "\"correlationId\":\"3f1c0b8e-5a39-4a39-9f55-0c6e8f4b7a11\",\"payload\":{}}"
    })
    void rejectsMessagesThatCanNeverBeProcessed(String raw) {
        assertThatThrownBy(() -> codec.decode(raw)).isInstanceOf(InvalidEventException.class);
    }
}
