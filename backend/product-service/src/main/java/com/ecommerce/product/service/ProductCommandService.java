package com.ecommerce.product.service;

import com.ecommerce.platform.messaging.DomainEventPublisher;
import com.ecommerce.platform.messaging.Topics;
import com.ecommerce.platform.web.ApiException;
import com.ecommerce.product.api.ProductDtos;
import com.ecommerce.product.api.ProductDtos.ImageRequest;
import com.ecommerce.product.api.ProductDtos.ProductRequest;
import com.ecommerce.product.api.ProductDtos.ProductResponse;
import com.ecommerce.product.api.ProductDtos.VariantRequest;
import com.ecommerce.product.domain.Brand;
import com.ecommerce.product.domain.Category;
import com.ecommerce.product.domain.Product;
import com.ecommerce.product.domain.ProductImage;
import com.ecommerce.product.domain.ProductStatus;
import com.ecommerce.product.domain.ProductVariant;
import com.ecommerce.product.repository.BrandRepository;
import com.ecommerce.product.repository.CategoryRepository;
import com.ecommerce.product.repository.ProductRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class ProductCommandService {

    private static final Logger log = LoggerFactory.getLogger(ProductCommandService.class);

    public record VariantSnapshot(String sku, String name, BigDecimal price, String currency, boolean active) {
    }

    /** Payload of ProductCreated and ProductUpdated. */
    public record ProductEvent(UUID productId, String name, ProductStatus status, List<VariantSnapshot> variants) {
    }

    private final ProductRepository products;
    private final CategoryRepository categories;
    private final BrandRepository brands;
    private final DomainEventPublisher events;
    private final ApplicationEventPublisher applicationEvents;

    public ProductCommandService(ProductRepository products, CategoryRepository categories, BrandRepository brands,
            DomainEventPublisher events, ApplicationEventPublisher applicationEvents) {
        this.products = products;
        this.categories = categories;
        this.brands = brands;
        this.events = events;
        this.applicationEvents = applicationEvents;
    }

    public ProductResponse create(ProductRequest request) {
        requireDistinctSkus(request);
        request.variants().forEach(v -> requireUnusedSku(v.sku()));
        Product product = Product.draft(request.name().strip(),
                Slugs.unique(request.name(), products::existsBySlug), request.description(),
                request.specifications(), category(request.categoryId()), brand(request.brandId()));
        Instant now = Instant.now();
        for (VariantRequest requested : request.variants()) {
            ProductVariant variant = product.addVariant(requested.sku(), requested.name(), requested.attributes());
            variant.update(requested.name(), requested.attributes(), requested.activeOrDefault());
            variant.openPrice(requested.price(), ProductDtos.CURRENCY, now);
        }
        replaceImages(product, request.images());
        product.recalculateMinPrice();
        Product saved = products.saveAndFlush(product);
        announce("ProductCreated", saved);
        log.info("Created product {}", saved.getId());
        return ProductResponse.from(saved);
    }

    /** Variants are matched by SKU. Omitted variants are deactivated so price history survives. */
    public ProductResponse update(UUID id, ProductRequest request) {
        requireDistinctSkus(request);
        Product product = require(id);
        product.updateDetails(request.name().strip(), request.description(), request.specifications(),
                category(request.categoryId()), brand(request.brandId()));

        Set<String> requestedSkus = request.variants().stream().map(VariantRequest::sku).collect(Collectors.toSet());
        product.getVariants().stream()
                .filter(v -> !requestedSkus.contains(v.getSku()))
                .forEach(ProductVariant::deactivate);

        Instant now = Instant.now();
        List<Runnable> pricesToOpen = new ArrayList<>();
        for (VariantRequest requested : request.variants()) {
            ProductVariant variant = product.variant(requested.sku()).orElseGet(() -> {
                requireUnusedSku(requested.sku());
                return product.addVariant(requested.sku(), requested.name(), requested.attributes());
            });
            variant.update(requested.name(), requested.attributes(), requested.activeOrDefault());
            variant.closePriceIfDifferent(requested.price(), ProductDtos.CURRENCY, now);
            pricesToOpen.add(() -> variant.openPrice(requested.price(), ProductDtos.CURRENCY, now));
        }
        // Closed prices must reach the database before new ones, because of the
        // one-open-price-per-variant unique index.
        products.flush();
        pricesToOpen.forEach(Runnable::run);

        replaceImages(product, request.images());
        product.recalculateMinPrice();
        if (product.isPublished() && product.getMinPrice() == null) {
            throw ApiException.unprocessable("PRODUCT_NOT_PUBLISHABLE",
                    "A published product needs at least one active variant");
        }
        products.flush();
        announce("ProductUpdated", product);
        return ProductResponse.from(product);
    }

    public ProductResponse publish(UUID id) {
        Product product = require(id);
        if (!product.isPublished()) {
            product.publish();
            products.flush();
            announce("ProductUpdated", product);
        }
        return ProductResponse.from(product);
    }

    public void archive(UUID id) {
        Product product = require(id);
        if (product.getStatus() != ProductStatus.ARCHIVED) {
            product.archive();
            products.flush();
            announce("ProductUpdated", product);
        }
    }

    private void announce(String eventType, Product product) {
        List<VariantSnapshot> variants = product.getVariants().stream()
                .map(v -> new VariantSnapshot(v.getSku(), v.getName(),
                        v.currentPrice().map(p -> p.getAmount()).orElse(null), ProductDtos.CURRENCY, v.isActive()))
                .toList();
        events.publish(Topics.PRODUCT_EVENTS, product.getId().toString(), eventType,
                new ProductEvent(product.getId(), product.getName(), product.getStatus(), variants));
        applicationEvents.publishEvent(new ProductChanged(product.getId(),
                product.getVariants().stream().map(ProductVariant::getSku).toList()));
    }

    private void replaceImages(Product product, List<ImageRequest> images) {
        List<ProductImage> replacement = new ArrayList<>();
        if (images != null) {
            for (int i = 0; i < images.size(); i++) {
                replacement.add(ProductImage.of(product, images.get(i).url(), images.get(i).altText(), i));
            }
        }
        product.replaceImages(replacement);
    }

    private Product require(UUID id) {
        return products.findById(id).orElseThrow(() -> ApiException.notFound("Product"));
    }

    private Category category(UUID id) {
        return categories.findById(id)
                .orElseThrow(() -> ApiException.unprocessable("UNKNOWN_CATEGORY", "Category does not exist"));
    }

    private Brand brand(UUID id) {
        if (id == null) {
            return null;
        }
        return brands.findById(id)
                .orElseThrow(() -> ApiException.unprocessable("UNKNOWN_BRAND", "Brand does not exist"));
    }

    private void requireUnusedSku(String sku) {
        if (products.existsBySku(sku)) {
            throw ApiException.conflict("DUPLICATE_SKU", "SKU " + sku + " is already in use");
        }
    }

    private static void requireDistinctSkus(ProductRequest request) {
        Set<String> seen = new HashSet<>();
        for (VariantRequest variant : request.variants()) {
            if (!seen.add(variant.sku())) {
                throw ApiException.conflict("DUPLICATE_SKU", "SKU " + variant.sku() + " appears more than once");
            }
        }
    }
}
