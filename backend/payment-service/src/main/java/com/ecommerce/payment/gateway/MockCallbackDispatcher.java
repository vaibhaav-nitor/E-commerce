package com.ecommerce.payment.gateway;

import java.util.UUID;

/** How the mock gateway "calls back" later, like a real provider's webhook. */
public interface MockCallbackDispatcher {

    /** Delivers the same signed callback {@code deliveries} times after the configured delay. */
    void scheduleAuthorizedCallback(UUID paymentId, int deliveries);
}
