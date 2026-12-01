package com.ecommerce.order.checkout;

import com.ecommerce.order.ordering.ShippingAddress;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record CheckoutRequest(@NotNull @Valid ShippingAddress shippingAddress,
        PaymentSimulation paymentSimulation) {
}
