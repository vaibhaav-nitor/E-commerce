package com.ecommerce.payment.config;

import com.ecommerce.platform.security.ServiceAuthorizationRules;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;

@Configuration
public class SecurityConfig {

    /** The webhook has no bearer token; it is authenticated by its HMAC signature. */
    @Bean
    ServiceAuthorizationRules paymentAuthorizationRules() {
        return registry -> registry
                .requestMatchers(HttpMethod.POST, "/api/v1/payments/webhooks/mock").permitAll();
    }
}
