package com.ecommerce.platform.messaging;

import com.ecommerce.platform.web.CorrelationContext;
import java.time.Instant;
import java.util.UUID;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Records an event in the transactional outbox. The relay sends it to Kafka after commit. */
public class DomainEventPublisher {

    private final OutboxRepository outbox;
    private final EventCodec codec;
    private final String source;

    public DomainEventPublisher(OutboxRepository outbox, EventCodec codec, String source) {
        this.outbox = outbox;
        this.codec = codec;
        this.source = source;
    }

    public EventEnvelope publish(String topic, String key, String eventType, Object payload) {
        return publish(topic, key, eventType, payload, CorrelationContext.currentOrNew());
    }

    public EventEnvelope publish(String topic, String key, String eventType, Object payload, UUID correlationId) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Events must be published inside the business transaction");
        }
        EventEnvelope envelope = new EventEnvelope(UUID.randomUUID(), eventType, EventEnvelope.VERSION, source,
                Instant.now(), correlationId, codec.toTree(payload));
        outbox.add(envelope, topic, key, codec.encode(envelope));
        return envelope;
    }
}
