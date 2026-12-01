package com.ecommerce.product.repository;

import com.ecommerce.product.domain.Product;
import com.ecommerce.product.domain.ProductStatus;
import com.ecommerce.product.domain.ProductVariant;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

public final class ProductSpecifications {

    private ProductSpecifications() {
    }

    /** All filters are optional; every value is bound as a query parameter. */
    public record Filter(String text, String categorySlug, String brandSlug, BigDecimal minPrice,
            BigDecimal maxPrice, ProductStatus status) {
    }

    public static Specification<Product> matching(Filter filter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (filter.status() != null) {
                predicates.add(cb.equal(root.get("status"), filter.status()));
            }
            if (hasText(filter.categorySlug())) {
                predicates.add(cb.equal(root.get("category").get("slug"), filter.categorySlug()));
            }
            if (hasText(filter.brandSlug())) {
                predicates.add(cb.equal(root.get("brand").get("slug"), filter.brandSlug()));
            }
            if (filter.minPrice() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("minPrice"), filter.minPrice()));
            }
            if (filter.maxPrice() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("minPrice"), filter.maxPrice()));
            }
            if (hasText(filter.text())) {
                String pattern = "%" + escapeLike(filter.text().strip().toLowerCase(Locale.ROOT)) + "%";
                Subquery<Integer> skuMatch = query.subquery(Integer.class);
                Root<ProductVariant> variant = skuMatch.from(ProductVariant.class);
                skuMatch.select(cb.literal(1)).where(cb.equal(variant.get("product"), root),
                        cb.like(cb.lower(variant.get("sku")), pattern, '\\'));
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern, '\\'),
                        cb.like(cb.lower(root.get("description")), pattern, '\\'),
                        cb.exists(skuMatch)));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    /** Makes user input literal inside a LIKE pattern. */
    static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
