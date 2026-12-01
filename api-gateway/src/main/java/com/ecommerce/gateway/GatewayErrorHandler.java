package com.ecommerce.gateway;

import java.net.ConnectException;
import java.net.UnknownHostException;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.reactive.error.ErrorWebExceptionHandler;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/** Turns proxying failures into the platform error format. */
@Component
@Order(-2)
class GatewayErrorHandler implements ErrorWebExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GatewayErrorHandler.class);

    private final GatewayErrorWriter errors;

    GatewayErrorHandler(GatewayErrorWriter errors) {
        this.errors = errors;
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable error) {
        if (exchange.getResponse().isCommitted()) {
            return Mono.error(error);
        }
        HttpStatus status = statusOf(error);
        if (status.is5xxServerError()) {
            log.warn("[{}] {} {} failed: {}", (Object) exchange.getAttribute(CorrelationIdWebFilter.ATTRIBUTE),
                    exchange.getRequest().getMethod(), exchange.getRequest().getPath().value(), error.toString());
        }
        String message = switch (status) {
            case SERVICE_UNAVAILABLE -> "The service is temporarily unavailable";
            case GATEWAY_TIMEOUT -> "The service did not respond in time";
            default -> status.getReasonPhrase();
        };
        return errors.write(exchange, status, status.name(), message);
    }

    static HttpStatus statusOf(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConnectException || cause instanceof UnknownHostException) {
                return HttpStatus.SERVICE_UNAVAILABLE;
            }
            if (cause instanceof TimeoutException || cause instanceof io.netty.handler.timeout.TimeoutException) {
                return HttpStatus.GATEWAY_TIMEOUT;
            }
        }
        if (error instanceof ResponseStatusException responseStatus) {
            HttpStatus resolved = HttpStatus.resolve(responseStatus.getStatusCode().value());
            return resolved == null ? HttpStatus.INTERNAL_SERVER_ERROR : resolved;
        }
        return HttpStatus.INTERNAL_SERVER_ERROR;
    }
}
