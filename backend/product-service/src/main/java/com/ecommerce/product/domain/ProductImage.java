package com.ecommerce.product.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "product_images")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductImage {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id")
    private Product product;

    private String url;
    private String altText;
    private int sortOrder;

    public static ProductImage of(Product product, String url, String altText, int sortOrder) {
        ProductImage image = new ProductImage();
        image.id = UUID.randomUUID();
        image.product = product;
        image.url = url;
        image.altText = altText;
        image.sortOrder = sortOrder;
        return image;
    }
}
