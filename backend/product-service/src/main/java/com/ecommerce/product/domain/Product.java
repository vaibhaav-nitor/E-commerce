package com.ecommerce.product.domain;

import com.ecommerce.platform.web.ApiException;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "products")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Product {

    @Id
    private UUID id;
    private String name;
    private String slug;
    private String description;

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, String> specifications = new LinkedHashMap<>();

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id")
    private Category category;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "brand_id")
    private Brand brand;

    @Enumerated(EnumType.STRING)
    private ProductStatus status;

    private BigDecimal minPrice;

    @Version
    private Long version;

    private Instant createdAt;
    private Instant updatedAt;

    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position asc")
    @BatchSize(size = 50)
    private List<ProductVariant> variants = new ArrayList<>();

    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder asc")
    @BatchSize(size = 50)
    private List<ProductImage> images = new ArrayList<>();

    public static Product draft(String name, String slug, String description, Map<String, String> specifications,
            Category category, Brand brand) {
        Product product = new Product();
        product.id = UUID.randomUUID();
        product.slug = slug;
        product.status = ProductStatus.DRAFT;
        product.createdAt = Instant.now();
        product.updateDetails(name, description, specifications, category, brand);
        return product;
    }

    public void updateDetails(String name, String description, Map<String, String> specifications,
            Category category, Brand brand) {
        this.name = name;
        this.description = description;
        this.specifications = specifications == null ? new LinkedHashMap<>() : new LinkedHashMap<>(specifications);
        this.category = category;
        this.brand = brand;
        this.updatedAt = Instant.now();
    }

    public Optional<ProductVariant> variant(String sku) {
        return variants.stream().filter(v -> v.getSku().equals(sku)).findFirst();
    }

    public ProductVariant addVariant(String sku, String name, Map<String, String> attributes) {
        ProductVariant variant = ProductVariant.create(this, sku, name, attributes, variants.size());
        variants.add(variant);
        return variant;
    }

    public void replaceImages(List<ProductImage> replacement) {
        images.clear();
        images.addAll(replacement);
    }

    /** Must be called after variants or prices change. */
    public void recalculateMinPrice() {
        minPrice = variants.stream()
                .filter(ProductVariant::isActive)
                .flatMap(v -> v.currentPrice().stream())
                .map(ProductPrice::getAmount)
                .min(Comparator.naturalOrder())
                .orElse(null);
        updatedAt = Instant.now();
    }

    public void publish() {
        if (minPrice == null) {
            throw ApiException.unprocessable("PRODUCT_NOT_PUBLISHABLE",
                    "A product needs at least one active, priced variant before it can be published");
        }
        status = ProductStatus.PUBLISHED;
        updatedAt = Instant.now();
    }

    public void archive() {
        status = ProductStatus.ARCHIVED;
        updatedAt = Instant.now();
    }

    public boolean isPublished() {
        return status == ProductStatus.PUBLISHED;
    }
}
