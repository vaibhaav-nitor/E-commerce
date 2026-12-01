package com.ecommerce.order.cart;

import static org.assertj.core.api.Assertions.assertThat;

import com.ecommerce.order.config.OrderServiceProperties;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PriceCalculatorTest {

    private final PriceCalculator calculator = new PriceCalculator(new OrderServiceProperties(
            URI.create("http://unused"), Duration.ofSeconds(1), Duration.ofSeconds(1), new BigDecimal("5.00"),
            new BigDecimal("50.00"), Duration.ofMinutes(15), true));

    @Test
    void sumsLinesExactly() {
        PriceCalculator.Totals totals = calculator.totals(List.of(line("0.10", 3), line("0.20", 1)));

        assertThat(totals.subtotal()).isEqualTo(new BigDecimal("0.50"));
        assertThat(totals.total()).isEqualTo(new BigDecimal("5.50"));
    }

    @ParameterizedTest(name = "subtotal {0} -> shipping {1}")
    @CsvSource({"49.99, 5.00", "50.00, 0.00", "50.01, 0.00"})
    void shippingIsFreeFromTheThreshold(String price, String shipping) {
        assertThat(calculator.totals(List.of(line(price, 1))).shippingFee()).isEqualTo(new BigDecimal(shipping));
    }

    @Test
    void anEmptyCartCostsNothing() {
        assertThat(calculator.totals(List.of()).total()).isEqualTo(new BigDecimal("0.00"));
    }

    private static PriceCalculator.Line line(String price, int quantity) {
        return new PriceCalculator.Line(new BigDecimal(price), quantity);
    }
}
