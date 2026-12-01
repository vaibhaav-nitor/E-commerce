package com.ecommerce.payment.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("payment-service")
public record PaymentServiceProperties(
        String webhookSecret,
        Duration webhookTolerance,
        int gatewayMaxAttempts,
        Duration gatewayRetryDelay,
        Duration mockTimeoutDelay,
        Duration mockCallbackDelay,
        boolean simulationEnabled) {

    public PaymentServiceProperties {
        if (webhookSecret == null || webhookSecret.length() < 16) {
            throw new IllegalArgumentException("payment-service.webhook-secret must be at least 16 characters");
        }
        if (gatewayMaxAttempts < 1) {
            throw new IllegalArgumentException("payment-service.gateway-max-attempts must be at least 1");
        }
    }

    @Override
    public String toString() {
        return "PaymentServiceProperties[secret redacted]";
    }
}
