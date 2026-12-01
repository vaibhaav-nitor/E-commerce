package com.ecommerce.platform.idempotency;

import com.ecommerce.platform.web.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * {@code Idempotency-Key} support.
 *
 * <ol>
 * <li>{@link #claim} commits an {@code IN_PROGRESS} record on its own;</li>
 * <li>the caller does its work, calling {@link #complete} inside the business transaction;</li>
 * <li>on failure the caller calls {@link #release} so the client can retry.</li>
 * </ol>
 * A claim left behind by a crashed process can be taken over once its lock expires. The claim
 * token stops the original, slow request from also completing.
 */
public class IdempotencyStore {

    public static final int MAX_KEY_LENGTH = 100;
    private static final int LOCK_SECONDS = 60;

    /** Either a fresh claim ({@code resourceId == null}) or a replay of a completed request. */
    public record Claim(String scope, UUID ownerId, String key, UUID token, UUID resourceId) {

        public boolean isReplay() {
            return resourceId != null;
        }
    }

    private record Row(String requestHash, String status, UUID resourceId, Timestamp lockedUntil) {
    }

    private final JdbcTemplate jdbc;
    private final TransactionTemplate requiresNew;

    public IdempotencyStore(JdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public static String hash(String canonicalRequest) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(canonicalRequest.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }

    public Claim claim(String scope, UUID ownerId, String key, String requestHash) {
        if (key == null || key.isBlank() || key.length() > MAX_KEY_LENGTH) {
            throw ApiException.badRequest("INVALID_IDEMPOTENCY_KEY",
                    "Idempotency-Key must contain 1 to " + MAX_KEY_LENGTH + " characters");
        }
        return requiresNew.execute(status -> {
            UUID token = UUID.randomUUID();
            int inserted = jdbc.update("""
                    INSERT INTO idempotency_records
                        (scope, owner_id, idempotency_key, request_hash, status, claim_token, locked_until)
                    VALUES (?, ?, ?, ?, 'IN_PROGRESS', ?, now() + make_interval(secs => ?))
                    ON CONFLICT (scope, owner_id, idempotency_key) DO NOTHING""",
                    scope, ownerId, key, requestHash, token, LOCK_SECONDS);
            if (inserted == 1) {
                return new Claim(scope, ownerId, key, token, null);
            }
            Row row = jdbc.queryForObject("""
                    SELECT request_hash, status, resource_id, locked_until FROM idempotency_records
                    WHERE scope = ? AND owner_id = ? AND idempotency_key = ? FOR UPDATE""",
                    (rs, i) -> new Row(rs.getString(1), rs.getString(2), rs.getObject(3, UUID.class),
                            rs.getTimestamp(4)),
                    scope, ownerId, key);
            if (!row.requestHash().equals(requestHash)) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "IDEMPOTENCY_KEY_REUSED",
                        "This Idempotency-Key was already used with a different request");
            }
            if ("COMPLETED".equals(row.status())) {
                return new Claim(scope, ownerId, key, null, row.resourceId());
            }
            int takenOver = jdbc.update("""
                    UPDATE idempotency_records
                    SET claim_token = ?, locked_until = now() + make_interval(secs => ?)
                    WHERE scope = ? AND owner_id = ? AND idempotency_key = ? AND locked_until < now()""",
                    token, LOCK_SECONDS, scope, ownerId, key);
            if (takenOver == 1) {
                return new Claim(scope, ownerId, key, token, null);
            }
            throw ApiException.conflict("REQUEST_IN_PROGRESS",
                    "A request with this Idempotency-Key is still being processed");
        });
    }

    /** Must run inside the business transaction so the result and the record commit together. */
    public void complete(Claim claim, UUID resourceId) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("complete() must run inside the business transaction");
        }
        int updated = jdbc.update("""
                UPDATE idempotency_records SET status = 'COMPLETED', resource_id = ?
                WHERE scope = ? AND owner_id = ? AND idempotency_key = ?
                  AND claim_token = ? AND status = 'IN_PROGRESS'""",
                resourceId, claim.scope(), claim.ownerId(), claim.key(), claim.token());
        if (updated != 1) {
            throw ApiException.conflict("REQUEST_IN_PROGRESS", "The request was taken over by a retry");
        }
    }

    public void release(Claim claim) {
        requiresNew.executeWithoutResult(status -> jdbc.update("""
                DELETE FROM idempotency_records
                WHERE scope = ? AND owner_id = ? AND idempotency_key = ?
                  AND claim_token = ? AND status = 'IN_PROGRESS'""",
                claim.scope(), claim.ownerId(), claim.key(), claim.token()));
    }
}
