package com.ecommerce.product.service;

import com.ecommerce.product.config.CacheConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Evicts after commit, so a concurrent read cannot re-cache the old row. */
@Component
class ProductCacheEvictor {

    private static final Logger log = LoggerFactory.getLogger(ProductCacheEvictor.class);

    private final CacheManager cacheManager;

    ProductCacheEvictor(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onProductChanged(ProductChanged change) {
        evict(CacheConfig.PRODUCTS, change.productId().toString());
        change.skus().forEach(sku -> evict(CacheConfig.SKUS, sku));
    }

    private void evict(String cacheName, Object key) {
        Cache cache = cacheManager.getCache(cacheName);
        if (cache == null) {
            return;
        }
        try {
            cache.evict(key);
        } catch (RuntimeException ex) {
            // The change is already committed; the entry expires with its TTL.
            log.warn("Could not evict {} from cache {}: {}", key, cacheName, ex.getMessage());
        }
    }
}
