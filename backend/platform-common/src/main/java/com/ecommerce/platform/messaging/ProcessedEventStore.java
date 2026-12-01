package com.ecommerce.platform.messaging;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** Remembers which events a consumer group has handled. */
public class ProcessedEventStore {

    private final JdbcTemplate jdbc;

    public ProcessedEventStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Call inside the transaction that applies the event. Returns {@code false} when the event was
     * already handled. A concurrent duplicate blocks on the primary key until this one commits.
     */
    public boolean markProcessed(UUID eventId, String consumerGroup) {
        return jdbc.update("""
                INSERT INTO processed_events (event_id, consumer_group) VALUES (?, ?)
                ON CONFLICT DO NOTHING""", eventId, consumerGroup) == 1;
    }

    public boolean isProcessed(UUID eventId, String consumerGroup) {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM processed_events WHERE event_id = ? AND consumer_group = ?",
                Integer.class, eventId, consumerGroup);
        return count != null && count > 0;
    }
}
