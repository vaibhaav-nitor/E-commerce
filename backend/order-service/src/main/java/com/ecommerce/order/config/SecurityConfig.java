package com.ecommerce.order.config;

import com.ecommerce.platform.security.ServiceAuthorizationRules;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;

@Configuration
public class SecurityConfig {

    @Bean
    ServiceAuthorizationRules orderAuthorizationRules() {
        return registry -> registry
                // Shoppers can see availability before signing in. Listing all stock is admin only.
                .requestMatchers(HttpMethod.GET, "/api/v1/inventory/*").permitAll();
    }
}
