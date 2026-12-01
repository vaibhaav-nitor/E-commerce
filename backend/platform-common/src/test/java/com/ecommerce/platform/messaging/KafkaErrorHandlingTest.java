package com.ecommerce.platform.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.CannotCreateTransactionException;

class KafkaErrorHandlingTest {

    /** These are retried until they clear, so a database outage never dead-letters events. */
    @Test
    void databaseOutagesAreRecognisedEvenWhenWrapped() {
        assertThat(KafkaErrorHandling.isInfrastructureOutage(
                new RuntimeException(new CannotCreateTransactionException("no connection")))).isTrue();
        assertThat(KafkaErrorHandling.isInfrastructureOutage(
                new DataAccessResourceFailureException("down"))).isTrue();
    }

    @Test
    void otherFailuresUseBoundedRetries() {
        assertThat(KafkaErrorHandling.isInfrastructureOutage(new IllegalStateException("bug"))).isFalse();
        assertThat(KafkaErrorHandling.isInfrastructureOutage(
                new DataIntegrityViolationException("constraint"))).isFalse();
    }
}
