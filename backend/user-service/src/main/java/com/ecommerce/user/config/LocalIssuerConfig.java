package com.ecommerce.user.config;

import com.ecommerce.user.service.SigningKeyProvider;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** Token signing and verification when this service is the identity provider. */
@Configuration
public class LocalIssuerConfig {

    @Bean
    RSAKey signingKey(SigningKeyProvider provider) {
        return provider.loadOrCreate();
    }

    @Bean
    JwtEncoder jwtEncoder(RSAKey signingKey) {
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(signingKey)));
    }

    /** Verify our own tokens locally instead of calling our own JWKS endpoint. */
    @Bean
    @ConditionalOnProperty(name = "user-service.jwt.local-issuer", havingValue = "true", matchIfMissing = true)
    JwtDecoder localJwtDecoder(RSAKey signingKey, @Value("${platform.security.jwt.issuer}") String issuer)
            throws JOSEException {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(signingKey.toRSAPublicKey()).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(issuer));
        return decoder;
    }
}
