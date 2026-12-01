package com.ecommerce.product.repository;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ProductSpecificationsTest {

    @Test
    void searchTextIsTreatedLiterallyInLikePatterns() {
        assertThat(ProductSpecifications.escapeLike("100%_off\\")).isEqualTo("100\\%\\_off\\\\");
    }
}
