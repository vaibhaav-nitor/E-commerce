package com.ecommerce.platform.messaging;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.UUID;

/** The envelope shared by every event. Payload shapes are owned by producers; see docs/events.md. */
public record EventEnvelope(
        UUID eventId,
        String eventType,
        String eventVersion,
        String source,
        Instant timestamp,
        UUID correlationId,
        JsonNode payload) {

    public static final String VERSION = "1.0";
}
