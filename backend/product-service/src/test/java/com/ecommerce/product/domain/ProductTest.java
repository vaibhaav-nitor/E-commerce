package com.ecommerce.product.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ecommerce.platform.web.ApiException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ProductTest {

    private final Product product = Product.draft("Lamp", "lamp", "A lamp", Map.of(),
            Category.create("Home", "home", null, null), null);

    @Test
    void cannotBePublishedWithoutAPricedActiveVariant() {
        product.recalculateMinPrice();

        assertThatThrownBy(product::publish).isInstanceOf(ApiException.class);
        assertThat(product.getStatus()).isEqualTo(ProductStatus.DRAFT);
    }

    @Test
    void minimumPriceIgnoresInactiveVariants() {
        priced("LAMP-001", "20.00");
        priced("LAMP-002", "10.00").deactivate();

        product.recalculateMinPrice();
        product.publish();

        assertThat(product.getMinPrice()).isEqualByComparingTo("20.00");
        assertThat(product.isPublished()).isTrue();
    }

    @Test
    void changingAPriceClosesTheOldOneAndKeepsHistory() {
        ProductVariant variant = priced("LAMP-001", "20.00");
        Instant later = Instant.now().plusSeconds(60);

        variant.closePriceIfDifferent(new BigDecimal("25.00"), "USD", later);
        variant.openPrice(new BigDecimal("25.00"), "USD", later);

        assertThat(variant.getPrices()).hasSize(2);
        assertThat(variant.currentPrice()).get()
                .satisfies(p -> assertThat(p.getAmount()).isEqualByComparingTo("25.00"));
        assertThat(variant.getPrices()).filteredOn(p -> p.getValidTo() != null).singleElement()
                .satisfies(p -> assertThat(p.getAmount()).isEqualByComparingTo("20.00"));
    }

    @Test
    void anUnchangedPriceCreatesNoHistory() {
        ProductVariant variant = priced("LAMP-001", "20.00");

        assertThat(variant.closePriceIfDifferent(new BigDecimal("20.0"), "USD", Instant.now())).isEmpty();
        variant.openPrice(new BigDecimal("20.0"), "USD", Instant.now());

        assertThat(variant.getPrices()).hasSize(1);
    }

    private ProductVariant priced(String sku, String amount) {
        ProductVariant variant = product.addVariant(sku, "Standard", Map.of());
        variant.openPrice(new BigDecimal(amount), "USD", Instant.now());
        return variant;
    }
}
