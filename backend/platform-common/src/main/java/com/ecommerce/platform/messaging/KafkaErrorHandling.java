package com.ecommerce.platform.messaging;

import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.util.backoff.BackOff;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Retry and dead-letter policy:
 * <ul>
 * <li>infrastructure outages (database down) are retried until they clear, so nothing is lost;</li>
 * <li>other processing errors get bounded exponential retries, then go to {@code <topic>.DLT};</li>
 * <li>malformed events go to the dead-letter topic immediately.</li>
 * </ul>
 */
public final class KafkaErrorHandling {

    private static final Logger log = LoggerFactory.getLogger(KafkaErrorHandling.class);

    private KafkaErrorHandling() {
    }

    public static DefaultErrorHandler errorHandler(KafkaTemplate<String, String> template, int maxRetries,
            long initialIntervalMs) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(template,
                // A negative partition lets the producer choose one.
                (record, ex) -> new TopicPartition(record.topic() + Topics.DEAD_LETTER_SUFFIX, -1));

        ExponentialBackOffWithMaxRetries bounded = new ExponentialBackOffWithMaxRetries(maxRetries);
        bounded.setInitialInterval(initialIntervalMs);
        bounded.setMultiplier(2.0);

        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, bounded);
        BackOff untilRecovered = new FixedBackOff(2_000L, FixedBackOff.UNLIMITED_ATTEMPTS);
        handler.setBackOffFunction((record, ex) -> isInfrastructureOutage(ex) ? untilRecovered : null);
        handler.addNotRetryableExceptions(InvalidEventException.class);
        handler.setRetryListeners((record, ex, attempt) -> log.warn("Delivery attempt {} failed for {}-{}@{}: {}",
                attempt, record.topic(), record.partition(), record.offset(), rootCause(ex).toString()));
        return handler;
    }

    static boolean isInfrastructureOutage(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof CannotCreateTransactionException
                    || cause instanceof DataAccessResourceFailureException
                    || cause instanceof TransientDataAccessException) {
                return true;
            }
        }
        return false;
    }

    private static Throwable rootCause(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause;
    }
}
