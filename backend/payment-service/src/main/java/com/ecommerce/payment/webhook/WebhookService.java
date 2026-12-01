package com.ecommerce.payment.webhook;

import com.ecommerce.payment.domain.Payment;
import com.ecommerce.payment.repository.PaymentLogRepository;
import com.ecommerce.payment.repository.PaymentRepository;
import com.ecommerce.payment.service.PaymentEvents;
import com.ecommerce.platform.web.ApiException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class WebhookService {

    public static final String AUTHORIZED = "payment.authorized";
    public static final String FAILED = "payment.failed";
    private static final Logger log = LoggerFactory.getLogger(WebhookService.class);

    public enum Outcome {
        PROCESSED,
        DUPLICATE,
        IGNORED
    }

    public record Notification(String eventId, String type, UUID paymentId, String reason) {
    }

    private final WebhookSignatures signatures;
    private final PaymentRepository payments;
    private final PaymentLogRepository paymentLog;
    private final PaymentEvents events;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transaction;

    public WebhookService(WebhookSignatures signatures, PaymentRepository payments, PaymentLogRepository paymentLog,
            PaymentEvents events, ObjectMapper objectMapper, PlatformTransactionManager transactionManager) {
        this.signatures = signatures;
        this.payments = payments;
        this.paymentLog = paymentLog;
        this.events = events;
        this.objectMapper = objectMapper;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** The signature is checked over the raw bytes before anything is parsed or stored. */
    public Outcome receive(String signatureHeader, String rawBody) {
        signatures.verify(signatureHeader, rawBody);
        Notification notification = parse(rawBody);
        return transaction.execute(status -> {
            if (!paymentLog.recordWebhook(notification.eventId(), notification.paymentId(), notification.type(),
                    rawBody)) {
                log.info("Ignoring duplicate webhook {}", notification.eventId());
                return Outcome.DUPLICATE;
            }
            Payment payment = payments.lockById(notification.paymentId())
                    .orElseThrow(() -> ApiException.notFound("Payment"));
            Outcome outcome = apply(payment, notification);
            paymentLog.setWebhookResult(notification.eventId(), outcome.name());
            return outcome;
        });
    }

    private Outcome apply(Payment payment, Notification notification) {
        // A second guard: even a new event id cannot change a payment that is already resolved.
        if (!payment.getStatus().isAwaitingResult()) {
            return Outcome.IGNORED;
        }
        if (AUTHORIZED.equals(notification.type())) {
            payment.authorize(null);
            events.authorized(payment);
        } else {
            payment.fail(null, notification.reason() == null ? "PAYMENT_DECLINED" : notification.reason());
            events.failed(payment);
        }
        paymentLog.recordAttempt(payment.getId(), "WEBHOOK", notification.type().equals(AUTHORIZED)
                ? "APPROVED" : "DECLINED", notification.eventId());
        return Outcome.PROCESSED;
    }

    private Notification parse(String rawBody) {
        Notification notification;
        try {
            notification = objectMapper.readValue(rawBody, Notification.class);
        } catch (JsonProcessingException ex) {
            throw ApiException.badRequest("MALFORMED_REQUEST", "Webhook body is not valid JSON");
        }
        if (notification == null || notification.eventId() == null || notification.eventId().isBlank()
                || notification.eventId().length() > 100 || notification.paymentId() == null
                || !(AUTHORIZED.equals(notification.type()) || FAILED.equals(notification.type()))) {
            throw ApiException.badRequest("VALIDATION_FAILED",
                    "Webhook requires eventId, paymentId and a supported type");
        }
        return notification;
    }
}
