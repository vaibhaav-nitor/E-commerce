package com.ecommerce.order.config;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("order-service")
public record OrderServiceProperties(
        URI productServiceUrl,
        Duration productConnectTimeout,
        Duration productReadTimeout,
        BigDecimal shippingFee,
        BigDecimal freeShippingThreshold,
        Duration paymentTimeout,
        boolean paymentSimulationEnabled) {
}
