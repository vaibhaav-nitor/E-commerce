package com.ecommerce.platform.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

public class EventCodec {

    private final ObjectMapper mapper;

    public EventCodec(ObjectMapper objectMapper) {
        this.mapper = objectMapper.copy()
                // Consumers ignore fields they do not know, so producers can add fields safely.
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    }

    public EventEnvelope decode(String json) {
        EventEnvelope envelope;
        try {
            envelope = mapper.readValue(json, EventEnvelope.class);
        } catch (JsonProcessingException | IllegalArgumentException ex) {
            throw new InvalidEventException("Message is not a valid event envelope", ex);
        }
        if (envelope == null || envelope.eventId() == null || envelope.eventType() == null
                || envelope.correlationId() == null || envelope.payload() == null) {
            throw new InvalidEventException("Event envelope is missing required fields");
        }
        if (envelope.eventVersion() == null || !envelope.eventVersion().startsWith("1.")) {
            throw new InvalidEventException("Unsupported event version " + envelope.eventVersion());
        }
        return envelope;
    }

    public <T> T payload(EventEnvelope envelope, Class<T> type) {
        try {
            return mapper.treeToValue(envelope.payload(), type);
        } catch (JsonProcessingException | IllegalArgumentException ex) {
            throw new InvalidEventException("Invalid payload for " + envelope.eventType(), ex);
        }
    }

    public String encode(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Cannot serialise " + value.getClass().getSimpleName(), ex);
        }
    }

    public com.fasterxml.jackson.databind.JsonNode toTree(Object value) {
        return mapper.valueToTree(value);
    }
}
