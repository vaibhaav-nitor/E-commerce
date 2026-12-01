package com.ecommerce.platform.messaging;

import java.util.Comparator;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;

/** JDBC access to {@code outbox_events}; joins the caller's JPA transaction. */
public class OutboxRepository {

    public record Pending(long seq, String topic, String key, String body) {
    }

    private final JdbcTemplate jdbc;

    public OutboxRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    void add(EventEnvelope event, String topic, String key, String body) {
        jdbc.update("""
                INSERT INTO outbox_events (event_id, event_type, topic, message_key, body)
                VALUES (?, ?, ?, ?, ?)""",
                event.eventId(), event.eventType(), topic, key, body);
    }

    /**
     * Leases the oldest unpublished rows. The lease lets the caller send to Kafka without holding
     * a database transaction; if the process dies the lease expires and the rows are re-sent.
     * Nothing is claimed while another lease is live, which preserves publication order.
     */
    List<Pending> claim(int batchSize, int leaseSeconds) {
        return jdbc.query("""
                WITH candidates AS (
                    SELECT seq FROM outbox_events
                    WHERE published_at IS NULL
                      AND NOT EXISTS (SELECT 1 FROM outbox_events l
                                      WHERE l.published_at IS NULL AND l.locked_until > now())
                    ORDER BY seq
                    LIMIT ?
                    FOR UPDATE SKIP LOCKED)
                UPDATE outbox_events o SET locked_until = now() + make_interval(secs => ?)
                FROM candidates c WHERE o.seq = c.seq
                RETURNING o.seq, o.topic, o.message_key, o.body""",
                        (rs, row) -> new Pending(rs.getLong("seq"), rs.getString("topic"),
                                rs.getString("message_key"), rs.getString("body")),
                        batchSize, leaseSeconds)
                .stream().sorted(Comparator.comparingLong(Pending::seq)).toList();
    }

    void markPublished(long seq) {
        jdbc.update("UPDATE outbox_events SET published_at = now(), locked_until = NULL WHERE seq = ?", seq);
    }

    void markFailed(long seq, String error) {
        jdbc.update("""
                UPDATE outbox_events SET attempts = attempts + 1, last_error = ?, locked_until = NULL
                WHERE seq = ?""", error == null ? null : error.substring(0, Math.min(500, error.length())), seq);
    }

    void release(long seq) {
        jdbc.update("UPDATE outbox_events SET locked_until = NULL WHERE seq = ?", seq);
    }

    public long countPending() {
        Long count = jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE published_at IS NULL",
                Long.class);
        return count == null ? 0 : count;
    }
}
