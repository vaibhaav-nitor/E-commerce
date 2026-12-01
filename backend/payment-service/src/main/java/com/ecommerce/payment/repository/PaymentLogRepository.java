package com.ecommerce.payment.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Append-only attempt history and webhook receipts. */
@Repository
public class PaymentLogRepository {

    public record Attempt(int attemptNumber, String operation, String outcome, String detail, Instant createdAt) {
    }

    private final JdbcTemplate jdbc;

    public PaymentLogRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void recordAttempt(UUID paymentId, String operation, String outcome, String detail) {
        jdbc.update("""
                INSERT INTO payment_attempts (id, payment_id, attempt_number, operation, outcome, detail)
                SELECT ?, ?, coalesce(max(attempt_number), 0) + 1, ?, ?, ?
                FROM payment_attempts WHERE payment_id = ?""",
                UUID.randomUUID(), paymentId, operation, outcome, detail, paymentId);
    }

    public List<Attempt> attempts(UUID paymentId) {
        return jdbc.query("""
                SELECT attempt_number, operation, outcome, detail, created_at FROM payment_attempts
                WHERE payment_id = ? ORDER BY attempt_number""",
                (rs, i) -> {
                    Timestamp created = rs.getTimestamp("created_at");
                    return new Attempt(rs.getInt("attempt_number"), rs.getString("operation"),
                            rs.getString("outcome"), rs.getString("detail"), created.toInstant());
                }, paymentId);
    }

    /**
     * Claims a provider event id. A concurrent duplicate blocks on the unique index until the
     * first delivery commits.
     *
     * @return false when this event id was already received
     */
    public boolean recordWebhook(String providerEventId, UUID paymentId, String eventType, String payload) {
        return jdbc.update("""
                INSERT INTO payment_webhook_events (id, provider_event_id, payment_id, event_type, result, payload)
                VALUES (?, ?, ?, ?, 'RECEIVED', ?)
                ON CONFLICT (provider_event_id) DO NOTHING""",
                UUID.randomUUID(), providerEventId, paymentId, eventType, payload) == 1;
    }

    public void setWebhookResult(String providerEventId, String result) {
        jdbc.update("UPDATE payment_webhook_events SET result = ? WHERE provider_event_id = ?", result,
                providerEventId);
    }
}
