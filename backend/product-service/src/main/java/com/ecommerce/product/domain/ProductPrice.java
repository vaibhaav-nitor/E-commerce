package com.ecommerce.product.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "product_prices")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductPrice {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "variant_id")
    private ProductVariant variant;

    private BigDecimal amount;
    private String currency;
    private Instant validFrom;
    private Instant validTo;

    static ProductPrice open(ProductVariant variant, BigDecimal amount, String currency, Instant from) {
        ProductPrice price = new ProductPrice();
        price.id = UUID.randomUUID();
        price.variant = variant;
        price.amount = amount;
        price.currency = currency;
        price.validFrom = from;
        return price;
    }

    void close(Instant at) {
        this.validTo = at;
    }
}
