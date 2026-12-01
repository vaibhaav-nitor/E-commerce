package com.ecommerce.order.messaging;

import com.ecommerce.order.inventory.InventoryService;
import com.ecommerce.platform.messaging.EventCodec;
import com.ecommerce.platform.messaging.EventEnvelope;
import com.ecommerce.platform.messaging.InvalidEventException;
import com.ecommerce.platform.messaging.Topics;
import com.ecommerce.platform.web.CorrelationContext;
import java.util.List;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Gives every new catalogue SKU a zero-stock inventory record. The insert is naturally
 * idempotent, so no processed-event record is needed.
 */
@Component
class ProductEventListener {

    record Variant(String sku) {
    }

    record ProductPayload(List<Variant> variants) {
    }

    private final EventCodec codec;
    private final InventoryService inventory;

    ProductEventListener(EventCodec codec, InventoryService inventory) {
        this.codec = codec;
        this.inventory = inventory;
    }

    @KafkaListener(topics = Topics.PRODUCT_EVENTS, groupId = "order-service-catalogue")
    void onProductEvent(String message) {
        EventEnvelope event = codec.decode(message);
        if (!event.eventType().equals("ProductCreated") && !event.eventType().equals("ProductUpdated")) {
            return;
        }
        ProductPayload payload = codec.payload(event, ProductPayload.class);
        if (payload.variants() == null
                || payload.variants().stream().anyMatch(v -> v == null || v.sku() == null)) {
            throw new InvalidEventException(event.eventType() + " has no usable variants");
        }
        CorrelationContext.runWith(event.correlationId(),
                () -> payload.variants().forEach(v -> inventory.ensureExists(v.sku())));
    }
}
