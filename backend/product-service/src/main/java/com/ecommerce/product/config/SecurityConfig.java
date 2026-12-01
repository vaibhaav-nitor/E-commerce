package com.ecommerce.product.config;

import com.ecommerce.platform.security.ServiceAuthorizationRules;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;

@Configuration
public class SecurityConfig {

    /** The catalogue is public to read; writes require ADMIN (enforced on the controllers too). */
    @Bean
    ServiceAuthorizationRules productAuthorizationRules() {
        return registry -> registry
                .requestMatchers(HttpMethod.GET, "/api/v1/products", "/api/v1/products/**",
                        "/api/v1/categories", "/api/v1/brands").permitAll()
                .requestMatchers("/api/v1/products/**", "/api/v1/categories/**", "/api/v1/brands/**")
                .hasRole("ADMIN");
    }
}
