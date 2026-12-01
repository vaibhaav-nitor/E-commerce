package com.ecommerce.user.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("user-service")
public record UserServiceProperties(Jwt jwt, boolean jitProvisioning) {

    public record Jwt(boolean localIssuer, Duration ttl, String privateKey) {
    }
}
