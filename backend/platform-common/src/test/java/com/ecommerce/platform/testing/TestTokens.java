package com.ecommerce.platform.testing;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * Real signed tokens for tests. Security stays fully enabled; only the trusted key changes.
 * Import {@link DecoderConfig} into the test context.
 */
public final class TestTokens {

    public static final String ISSUER = "ecommerce-user-service";
    private static final RSAKey KEY = newKey();
    private static final RSAKey UNTRUSTED_KEY = newKey();

    private TestTokens() {
    }

    public static String customer(UUID userId) {
        return sign(KEY, userId, List.of("CUSTOMER"), ISSUER, Instant.now().plusSeconds(600));
    }

    public static String admin(UUID userId) {
        return sign(KEY, userId, List.of("ADMIN"), ISSUER, Instant.now().plusSeconds(600));
    }

    public static String expired(UUID userId) {
        return sign(KEY, userId, List.of("CUSTOMER"), ISSUER, Instant.now().minusSeconds(600));
    }

    public static String wrongSignature(UUID userId) {
        return sign(UNTRUSTED_KEY, userId, List.of("ADMIN"), ISSUER, Instant.now().plusSeconds(600));
    }

    public static String wrongIssuer(UUID userId) {
        return sign(KEY, userId, List.of("ADMIN"), "someone-else", Instant.now().plusSeconds(600));
    }

    private static String sign(RSAKey key, UUID userId, List<String> roles, String issuer, Instant expiry) {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(userId.toString())
                .issuer(issuer)
                .issueTime(Date.from(expiry.minusSeconds(900)))
                .expirationTime(Date.from(expiry))
                .claim("roles", roles)
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(),
                claims);
        try {
            jwt.sign(new RSASSASigner(key));
        } catch (JOSEException ex) {
            throw new IllegalStateException(ex);
        }
        return jwt.serialize();
    }

    private static RSAKey newKey() {
        try {
            return new RSAKeyGenerator(2048).keyID(UUID.randomUUID().toString()).generate();
        } catch (JOSEException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    public static class DecoderConfig {

        @Bean
        JwtDecoder testJwtDecoder() throws JOSEException {
            NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(KEY.toRSAPublicKey()).build();
            decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(ISSUER));
            return decoder;
        }
    }
}
