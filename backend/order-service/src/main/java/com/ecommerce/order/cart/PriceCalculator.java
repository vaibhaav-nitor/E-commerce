package com.ecommerce.order.cart;

import com.ecommerce.order.config.OrderServiceProperties;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.springframework.stereotype.Component;

/** Cart and order money rules. All amounts have two decimal places. */
@Component
public class PriceCalculator {

    public record Line(BigDecimal unitPrice, int quantity) {

        public BigDecimal total() {
            return money(unitPrice.multiply(BigDecimal.valueOf(quantity)));
        }
    }

    public record Totals(BigDecimal subtotal, BigDecimal shippingFee, BigDecimal total) {
    }

    private final BigDecimal shippingFee;
    private final BigDecimal freeShippingThreshold;

    public PriceCalculator(OrderServiceProperties properties) {
        this.shippingFee = money(properties.shippingFee());
        this.freeShippingThreshold = money(properties.freeShippingThreshold());
    }

    public Totals totals(List<Line> lines) {
        BigDecimal subtotal = money(lines.stream().map(Line::total).reduce(BigDecimal.ZERO, BigDecimal::add));
        boolean free = lines.isEmpty() || subtotal.compareTo(freeShippingThreshold) >= 0;
        BigDecimal shipping = free ? money(BigDecimal.ZERO) : shippingFee;
        return new Totals(subtotal, shipping, subtotal.add(shipping));
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
