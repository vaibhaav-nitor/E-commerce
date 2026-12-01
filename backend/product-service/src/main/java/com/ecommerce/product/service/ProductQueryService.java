package com.ecommerce.product.service;

import com.ecommerce.platform.web.ApiException;
import com.ecommerce.platform.web.PageResponse;
import com.ecommerce.product.api.ProductDtos;
import com.ecommerce.product.api.ProductDtos.ProductResponse;
import com.ecommerce.product.api.ProductDtos.ProductSummary;
import com.ecommerce.product.api.ProductDtos.SkuResponse;
import com.ecommerce.product.config.CacheConfig;
import com.ecommerce.product.domain.Product;
import com.ecommerce.product.domain.ProductStatus;
import com.ecommerce.product.domain.ProductVariant;
import com.ecommerce.product.repository.ProductRepository;
import com.ecommerce.product.repository.ProductSpecifications;
import java.util.UUID;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read side. Cached values are visibility-neutral; callers decide who may see unpublished
 * products.
 */
@Service
@Transactional(readOnly = true)
public class ProductQueryService {

    private final ProductRepository products;

    public ProductQueryService(ProductRepository products) {
        this.products = products;
    }

    @Cacheable(cacheNames = CacheConfig.PRODUCTS, key = "#id.toString()")
    public ProductResponse findById(UUID id) {
        return products.findById(id).map(ProductResponse::from)
                .orElseThrow(() -> ApiException.notFound("Product"));
    }

    @Cacheable(cacheNames = CacheConfig.SKUS, key = "#sku")
    public SkuResponse findBySku(String sku) {
        Product product = products.findBySku(sku)
                // Drafts have never been offered for sale, so their SKUs are not disclosed.
                .filter(p -> p.getStatus() != ProductStatus.DRAFT)
                .orElseThrow(() -> ApiException.notFound("SKU"));
        ProductVariant variant = product.variant(sku).orElseThrow(() -> ApiException.notFound("SKU"));
        var price = variant.currentPrice().orElse(null);
        return new SkuResponse(product.getId(), product.getName(), variant.getId(), variant.getSku(),
                variant.getName(), price == null ? null : price.getAmount(),
                price == null ? ProductDtos.CURRENCY : price.getCurrency(),
                product.isPublished() && variant.isActive() && price != null,
                product.getImages().isEmpty() ? null : product.getImages().get(0).getUrl());
    }

    public PageResponse<ProductSummary> search(ProductSpecifications.Filter filter, Pageable pageable) {
        if (filter.minPrice() != null && filter.maxPrice() != null
                && filter.minPrice().compareTo(filter.maxPrice()) > 0) {
            throw ApiException.badRequest("INVALID_PARAMETER", "minPrice must not exceed maxPrice");
        }
        return PageResponse.from(products.findAll(ProductSpecifications.matching(filter), pageable),
                ProductSummary::from);
    }
}
