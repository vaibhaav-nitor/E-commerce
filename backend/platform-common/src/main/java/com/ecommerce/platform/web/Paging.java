package com.ecommerce.platform.web;

import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** Builds a bounded {@link Pageable}; sort keys are restricted to an allow-list. */
public final class Paging {

    public static final int MAX_SIZE = 100;

    private Paging() {
    }

    /**
     * @param sort    {@code key} or {@code key,asc|desc}; {@code null} uses the default
     * @param allowed public sort key to entity property
     */
    public static Pageable of(int page, int size, String sort, Map<String, String> allowed, Sort defaultSort) {
        if (page < 0) {
            throw ApiException.badRequest("INVALID_PARAMETER", "page must be zero or greater");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw ApiException.badRequest("INVALID_PARAMETER", "size must be between 1 and " + MAX_SIZE);
        }
        Sort resolved = defaultSort;
        if (sort != null && !sort.isBlank()) {
            String[] parts = sort.split(",", 2);
            String property = allowed.get(parts[0]);
            if (property == null) {
                throw ApiException.badRequest("INVALID_PARAMETER",
                        "sort must be one of " + String.join(", ", allowed.keySet().stream().sorted().toList()));
            }
            Sort.Direction direction = Sort.Direction.ASC;
            if (parts.length == 2) {
                direction = Sort.Direction.fromOptionalString(parts[1]).orElseThrow(
                        () -> ApiException.badRequest("INVALID_PARAMETER", "sort direction must be asc or desc"));
            }
            resolved = Sort.by(direction, property);
        }
        // The id tie-breaker keeps pages stable when the sort column has duplicates.
        return PageRequest.of(page, size, resolved.and(Sort.by("id")));
    }
}
