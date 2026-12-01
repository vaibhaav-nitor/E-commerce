package com.ecommerce.product.service;

import java.util.List;
import java.util.UUID;

/** In-process notification used to evict cache entries after commit. */
public record ProductChanged(UUID productId, List<String> skus) {
}
