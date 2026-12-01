package com.ecommerce.platform.web;

import java.util.UUID;
import org.slf4j.MDC;

/** The correlation id of the current request or event, held in the logging MDC. */
public final class CorrelationContext {

    public static final String HEADER = "X-Correlation-Id";
    public static final String MDC_KEY = "correlationId";

    private CorrelationContext() {
    }

    public static String currentOrNull() {
        return MDC.get(MDC_KEY);
    }

    /** Returns the current id, or a new one for work that started without a request. */
    public static UUID currentOrNew() {
        return parseOrNew(MDC.get(MDC_KEY));
    }

    /** Accepts only UUIDs so that caller-supplied text can never be injected into logs or events. */
    public static UUID parseOrNew(String candidate) {
        if (candidate != null && candidate.length() == 36) {
            try {
                return UUID.fromString(candidate);
            } catch (IllegalArgumentException notAUuid) {
                return UUID.randomUUID();
            }
        }
        return UUID.randomUUID();
    }

    /** Runs the action with the given id in the MDC, restoring the previous value afterwards. */
    public static void runWith(UUID correlationId, Runnable action) {
        String previous = MDC.get(MDC_KEY);
        MDC.put(MDC_KEY, correlationId.toString());
        try {
            action.run();
        } finally {
            if (previous == null) {
                MDC.remove(MDC_KEY);
            } else {
                MDC.put(MDC_KEY, previous);
            }
        }
    }
}
