package com.ecommerce.platform.messaging;

import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;

/** At-least-once delivery of outbox rows to Kafka, in insertion order. */
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final int BATCH_SIZE = 50;
    private static final int LEASE_SECONDS = 60;
    private static final int SEND_TIMEOUT_SECONDS = 10;

    private final OutboxRepository outbox;
    private final KafkaTemplate<String, String> kafka;

    public OutboxRelay(OutboxRepository outbox, KafkaTemplate<String, String> kafka) {
        this.outbox = outbox;
        this.kafka = kafka;
    }

    @Scheduled(fixedDelayString = "${platform.outbox.poll-interval-ms:500}")
    public void publishPending() {
        List<OutboxRepository.Pending> batch = outbox.claim(BATCH_SIZE, LEASE_SECONDS);
        for (int i = 0; i < batch.size(); i++) {
            OutboxRepository.Pending event = batch.get(i);
            String failure = send(event);
            if (failure == null) {
                outbox.markPublished(event.seq());
            } else {
                log.warn("Outbox publish to {} failed; will retry: {}", event.topic(), failure);
                outbox.markFailed(event.seq(), failure);
                // Stop here so later events never overtake the failed one.
                batch.subList(i + 1, batch.size()).forEach(rest -> outbox.release(rest.seq()));
                return;
            }
        }
    }

    private String send(OutboxRepository.Pending event) {
        try {
            kafka.send(event.topic(), event.key(), event.body()).get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return null;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return "interrupted";
        } catch (ExecutionException | TimeoutException | KafkaException
                | org.apache.kafka.common.KafkaException ex) {
            return ex.getClass().getSimpleName() + ": " + ex.getMessage();
        }
    }
}
