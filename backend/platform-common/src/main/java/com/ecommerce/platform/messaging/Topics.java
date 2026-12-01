package com.ecommerce.platform.messaging;

import java.util.List;

public final class Topics {

    public static final String USER_EVENTS = "user.events";
    public static final String PRODUCT_EVENTS = "product.events";
    public static final String ORDER_EVENTS = "order.events";
    public static final String PAYMENT_EVENTS = "payment.events";

    public static final String DEAD_LETTER_SUFFIX = ".DLT";

    public static final List<String> ALL = List.of(USER_EVENTS, PRODUCT_EVENTS, ORDER_EVENTS, PAYMENT_EVENTS);

    private Topics() {
    }
}
