package com.ecommerce.platform.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

class PagingTest {

    private static final Map<String, String> KEYS = Map.of("price", "minPrice");

    @Test
    void mapsPublicSortKeysAndAddsAStableTieBreaker() {
        Pageable pageable = Paging.of(1, 10, "price,desc", KEYS, Sort.by("name"));

        assertThat(pageable.getSort().getOrderFor("minPrice").getDirection()).isEqualTo(Sort.Direction.DESC);
        assertThat(pageable.getSort().getOrderFor("id")).isNotNull();
        assertThat(pageable.getOffset()).isEqualTo(10);
    }

    @Test
    void rejectsUnknownSortKeysAndOutOfRangeSizes() {
        assertThatThrownBy(() -> Paging.of(0, 10, "passwordHash", KEYS, Sort.by("name")))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> Paging.of(0, 10, "price,sideways", KEYS, Sort.by("name")))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> Paging.of(0, 101, null, KEYS, Sort.by("name"))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> Paging.of(-1, 10, null, KEYS, Sort.by("name"))).isInstanceOf(ApiException.class);
    }

    @Test
    void correlationIdsFromClientsMustBeUuids() {
        String supplied = "3f1c0b8e-5a39-4a39-9f55-0c6e8f4b7a11";
        assertThat(CorrelationContext.parseOrNew(supplied)).hasToString(supplied);
        assertThat(CorrelationContext.parseOrNew("x\nforged log line")).isNotNull();
    }
}
