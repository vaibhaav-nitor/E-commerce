package com.ecommerce.payment.webhook;

import com.ecommerce.payment.config.PaymentServiceProperties;
import com.ecommerce.payment.gateway.MockCallbackDispatcher;
import com.ecommerce.platform.web.CorrelationContext;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Plays the provider's side of the webhook: builds, signs and delivers notifications through the
 * same verification path as the HTTP endpoint. Callbacks scheduled here are lost on restart, as
 * a real provider's might be; the order expiry job covers that case.
 */
@Component
public class MockWebhookSender implements MockCallbackDispatcher {

    private static final Logger log = LoggerFactory.getLogger(MockWebhookSender.class);

    private final WebhookSignatures signatures;
    // Looked up lazily to break the gateway -> sender -> webhook service construction cycle.
    private final ObjectProvider<WebhookService> webhooks;
    private final ObjectMapper objectMapper;
    private final PaymentServiceProperties properties;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();

    public MockWebhookSender(WebhookSignatures signatures, ObjectProvider<WebhookService> webhooks,
            ObjectMapper objectMapper, PaymentServiceProperties properties) {
        this.signatures = signatures;
        this.webhooks = webhooks;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    @Override
    public void scheduleAuthorizedCallback(UUID paymentId, int deliveries) {
        UUID correlationId = CorrelationContext.currentOrNew();
        scheduler.schedule(() -> CorrelationContext.runWith(correlationId, () -> {
            try {
                deliver(paymentId, WebhookService.AUTHORIZED, null, deliveries);
            } catch (RuntimeException ex) {
                log.error("Mock callback for payment {} failed", paymentId, ex);
            }
        }), properties.mockCallbackDelay().toMillis(), TimeUnit.MILLISECONDS);
    }

    /** Delivers one provider event {@code times} times, as an at-least-once provider would. */
    public List<WebhookService.Outcome> deliver(UUID paymentId, String type, String reason, int times) {
        String body;
        try {
            body = objectMapper.writeValueAsString(new WebhookService.Notification(
                    "evt_" + UUID.randomUUID(), type, paymentId, reason));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException(ex);
        }
        List<WebhookService.Outcome> outcomes = new ArrayList<>();
        for (int i = 0; i < times; i++) {
            outcomes.add(webhooks.getObject().receive(signatures.sign(body), body));
        }
        return outcomes;
    }

    @PreDestroy
    void shutdown() {
        scheduler.shutdownNow();
    }
}
