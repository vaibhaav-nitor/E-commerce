package com.ecommerce.gateway;

import java.net.InetSocketAddress;
import java.security.Principal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.support.ipresolver.RemoteAddressResolver;
import org.springframework.cloud.gateway.support.ipresolver.XForwardedRemoteAddressResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Mono;

@Configuration
class RateLimitConfig {

    /** Authenticated callers are limited per user, anonymous callers per address. */
    @Bean
    KeyResolver clientKeyResolver(@Value("${gateway.trusted-proxy-hops}") int trustedProxyHops) {
        RemoteAddressResolver addresses = trustedProxyHops > 0
                ? XForwardedRemoteAddressResolver.maxTrustedIndex(trustedProxyHops)
                : new RemoteAddressResolver() { };
        return exchange -> exchange.getPrincipal()
                .map(Principal::getName)
                .map(name -> "user:" + name)
                .switchIfEmpty(Mono.fromSupplier(() -> {
                    InetSocketAddress address = addresses.resolve(exchange);
                    return "ip:" + (address == null || address.getAddress() == null
                            ? "unknown" : address.getAddress().getHostAddress());
                }));
    }
}
