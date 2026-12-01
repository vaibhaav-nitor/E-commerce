package com.ecommerce.product.repository;

import com.ecommerce.product.domain.Product;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, UUID>, JpaSpecificationExecutor<Product> {

    boolean existsBySlug(String slug);

    boolean existsByCategoryId(UUID categoryId);

    boolean existsByBrandId(UUID brandId);

    @Query("select v.product from ProductVariant v where v.sku = :sku")
    Optional<Product> findBySku(@Param("sku") String sku);

    @Query("select count(v) > 0 from ProductVariant v where v.sku = :sku")
    boolean existsBySku(@Param("sku") String sku);
}
