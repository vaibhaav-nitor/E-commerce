package com.ecommerce.product.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "brands")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Brand {

    @Id
    private UUID id;
    private String name;
    private String slug;
    private String description;
    private Instant createdAt;

    public static Brand create(String name, String slug, String description) {
        Brand brand = new Brand();
        brand.id = UUID.randomUUID();
        brand.createdAt = Instant.now();
        brand.update(name, slug, description);
        return brand;
    }

    public void update(String name, String slug, String description) {
        this.name = name;
        this.slug = slug;
        this.description = description;
    }
}
