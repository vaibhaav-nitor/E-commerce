package com.ecommerce.product.api;

import com.ecommerce.product.domain.Brand;
import com.ecommerce.product.domain.Category;
import com.ecommerce.product.domain.Product;
import com.ecommerce.product.domain.ProductPrice;
import com.ecommerce.product.domain.ProductStatus;
import com.ecommerce.product.domain.ProductVariant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ProductDtos {

    public static final String SKU_PATTERN = "^[A-Z0-9][A-Z0-9-]{2,63}$";
    /** The platform trades in one currency so cart totals never mix currencies. */
    public static final String CURRENCY = "USD";

    private ProductDtos() {
    }

    public record VariantRequest(
            @NotBlank @Pattern(regexp = SKU_PATTERN,
                    message = "must be 3-64 upper-case letters, digits or hyphens") String sku,
            @NotBlank @Size(max = 120) String name,
            @Size(max = 20) Map<@NotBlank @Size(max = 40) String, @NotBlank @Size(max = 120) String> attributes,
            @NotNull @DecimalMin("0.01") @DecimalMax("1000000.00") @Digits(integer = 10, fraction = 2)
            BigDecimal price,
            Boolean active) {

        public boolean activeOrDefault() {
            return active == null || active;
        }
    }

    public record ImageRequest(
            @NotBlank @Size(max = 500) @Pattern(regexp = "^(/[^/\\s]\\S*|https?://\\S+)$",
                    message = "must be a site-relative path or an http(s) URL") String url,
            @Size(max = 200) String altText) {
    }

    public record ProductRequest(
            @NotBlank @Size(max = 160) String name,
            @NotBlank @Size(max = 4000) String description,
            @NotNull UUID categoryId,
            UUID brandId,
            @Size(max = 50) Map<@NotBlank @Size(max = 60) String, @NotBlank @Size(max = 300) String> specifications,
            @NotEmpty @Size(max = 50) List<@Valid @NotNull VariantRequest> variants,
            @Size(max = 10) List<@Valid @NotNull ImageRequest> images) {
    }

    public record NamedRef(UUID id, String name, String slug) {

        static NamedRef of(Category c) {
            return new NamedRef(c.getId(), c.getName(), c.getSlug());
        }

        static NamedRef of(Brand b) {
            return b == null ? null : new NamedRef(b.getId(), b.getName(), b.getSlug());
        }
    }

    public record VariantResponse(UUID id, String sku, String name, Map<String, String> attributes,
            BigDecimal price, String currency, boolean active) {

        static VariantResponse from(ProductVariant v) {
            ProductPrice price = v.currentPrice().orElse(null);
            return new VariantResponse(v.getId(), v.getSku(), v.getName(), new LinkedHashMap<>(v.getAttributes()),
                    price == null ? null : price.getAmount(), price == null ? CURRENCY : price.getCurrency(),
                    v.isActive());
        }
    }

    public record ImageResponse(String url, String altText) {
    }

    public record ProductResponse(UUID id, String name, String slug, String description,
            Map<String, String> specifications, NamedRef category, NamedRef brand, ProductStatus status,
            BigDecimal minPrice, String currency, List<VariantResponse> variants, List<ImageResponse> images,
            Instant createdAt, Instant updatedAt) {

        public static ProductResponse from(Product p) {
            return new ProductResponse(p.getId(), p.getName(), p.getSlug(), p.getDescription(),
                    new LinkedHashMap<>(p.getSpecifications()), NamedRef.of(p.getCategory()),
                    NamedRef.of(p.getBrand()), p.getStatus(), p.getMinPrice(), CURRENCY,
                    p.getVariants().stream().map(VariantResponse::from).toList(),
                    p.getImages().stream().map(i -> new ImageResponse(i.getUrl(), i.getAltText())).toList(),
                    p.getCreatedAt(), p.getUpdatedAt());
        }
    }

    public record ProductSummary(UUID id, String name, String slug, NamedRef category, NamedRef brand,
            ProductStatus status, BigDecimal minPrice, String currency, String imageUrl, String defaultSku,
            int variantCount) {

        public static ProductSummary from(Product p) {
            List<ProductVariant> active = p.getVariants().stream().filter(ProductVariant::isActive).toList();
            return new ProductSummary(p.getId(), p.getName(), p.getSlug(), NamedRef.of(p.getCategory()),
                    NamedRef.of(p.getBrand()), p.getStatus(), p.getMinPrice(), CURRENCY,
                    p.getImages().isEmpty() ? null : p.getImages().get(0).getUrl(),
                    active.isEmpty() ? null : active.get(0).getSku(), active.size());
        }
    }

    /** What order-service needs to price a line. */
    public record SkuResponse(UUID productId, String productName, UUID variantId, String sku, String variantName,
            BigDecimal price, String currency, boolean purchasable, String imageUrl) {
    }

    public record CategoryRequest(
            @NotBlank @Size(max = 100) String name,
            @Size(max = 500) String description,
            UUID parentId) {
    }

    public record CategoryResponse(UUID id, String name, String slug, String description, UUID parentId) {

        public static CategoryResponse from(Category c) {
            return new CategoryResponse(c.getId(), c.getName(), c.getSlug(), c.getDescription(), c.getParentId());
        }
    }

    public record BrandRequest(@NotBlank @Size(max = 100) String name, @Size(max = 500) String description) {
    }

    public record BrandResponse(UUID id, String name, String slug, String description) {

        public static BrandResponse from(Brand b) {
            return new BrandResponse(b.getId(), b.getName(), b.getSlug(), b.getDescription());
        }
    }
}
