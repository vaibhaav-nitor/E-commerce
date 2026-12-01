package com.ecommerce.order.ordering;

import com.ecommerce.order.config.OrderServiceProperties;
import com.ecommerce.platform.web.CorrelationContext;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Saga timeout: without it a lost or pending payment would hold stock forever. */
@Component
class OrderExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(OrderExpiryJob.class);
    private static final int BATCH = 50;

    private final OrderRepository orders;
    private final OrderSaga saga;
    private final OrderServiceProperties properties;

    OrderExpiryJob(OrderRepository orders, OrderSaga saga, OrderServiceProperties properties) {
        this.orders = orders;
        this.saga = saga;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${order-service.expiry-sweep-interval-ms:5000}")
    void expireUnpaidOrders() {
        Instant cutoff = Instant.now().minus(properties.paymentTimeout());
        for (UUID id : orders.findIdsByStatusOlderThan(OrderStatus.PENDING_PAYMENT, cutoff, Limit.of(BATCH))) {
            // One transaction per order, so one failure does not block the rest.
            CorrelationContext.runWith(UUID.randomUUID(), () -> {
                try {
                    saga.expire(id);
                } catch (RuntimeException ex) {
                    log.error("Could not expire order {}; it will be retried", id, ex);
                }
            });
        }
    }
}
