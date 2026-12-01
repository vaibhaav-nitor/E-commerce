package com.ecommerce.platform.web;

import java.time.Instant;
import java.util.List;

/** The single error body returned by every service. */
public record ApiError(
        Instant timestamp,
        int status,
        String code,
        String message,
        String path,
        String correlationId,
        List<Detail> details) {

    public record Detail(String field, String message) {
    }

    public static ApiError of(int status, String code, String message, String path, List<Detail> details) {
        return new ApiError(Instant.now(), status, code, message, path, CorrelationContext.currentOrNull(),
                details == null ? List.of() : details);
    }
}
