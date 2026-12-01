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
@Table(name = "categories")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Category {

    @Id
    private UUID id;
    private String name;
    private String slug;
    private String description;
    private UUID parentId;
    private Instant createdAt;

    public static Category create(String name, String slug, String description, UUID parentId) {
        Category category = new Category();
        category.id = UUID.randomUUID();
        category.createdAt = Instant.now();
        category.update(name, slug, description, parentId);
        return category;
    }

    public void update(String name, String slug, String description, UUID parentId) {
        this.name = name;
        this.slug = slug;
        this.description = description;
        this.parentId = parentId;
    }
}
