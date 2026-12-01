package com.ecommerce.product.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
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
import org.springframework.data.domain.Persistable;

@Entity
@Table(name = "product_variants")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductVariant implements Persistable<UUID> {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id")
    private Product product;

    private String sku;
    private String name;

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, String> attributes = new LinkedHashMap<>();

    private boolean active;
    private int position;

    @OneToMany(mappedBy = "variant", cascade = CascadeType.ALL)
    @OrderBy("validFrom desc")
    @BatchSize(size = 100)
    private List<ProductPrice> prices = new ArrayList<>();

    @jakarta.persistence.Transient
    private boolean isNew;

    static ProductVariant create(Product product, String sku, String name, Map<String, String> attributes,
            int position) {
        ProductVariant variant = new ProductVariant();
        variant.id = UUID.randomUUID();
        variant.product = product;
        variant.sku = sku;
        variant.position = position;
        variant.active = true;
        variant.isNew = true;
        variant.update(name, attributes, true);
        return variant;
    }

    public void update(String name, Map<String, String> attributes, boolean active) {
        this.name = name;
        this.attributes = attributes == null ? new LinkedHashMap<>() : new LinkedHashMap<>(attributes);
        this.active = active;
    }

    public void deactivate() {
        this.active = false;
    }

    public Optional<ProductPrice> currentPrice() {
        return prices.stream().filter(p -> p.getValidTo() == null).findFirst();
    }

    /**
     * Closes the current price and opens a new one, keeping history.
     *
     * @return the closed price, or empty if nothing changed or there was none
     */
    public Optional<ProductPrice> closePriceIfDifferent(BigDecimal amount, String currency, Instant now) {
        Optional<ProductPrice> current = currentPrice()
                .filter(p -> p.getAmount().compareTo(amount) != 0 || !p.getCurrency().equals(currency));
        current.ifPresent(p -> p.close(now));
        return current;
    }

    public void openPrice(BigDecimal amount, String currency, Instant now) {
        if (currentPrice().isEmpty()) {
            prices.add(0, ProductPrice.open(this, amount, currency, now));
        }
    }

    @Override
    public boolean isNew() {
        return isNew;
    }
}
