package com.ecommerce.user.service;

import com.ecommerce.user.config.UserServiceProperties;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Supplies the RSA signing key: from {@code JWT_PRIVATE_KEY} if set, otherwise generated once and
 * stored in user_db so that restarts and replicas share it. The database option is intended for
 * local testing only.
 */
@Component
public class SigningKeyProvider {

    private final JdbcTemplate jdbc;
    private final UserServiceProperties properties;

    // Depending on the Flyway initializer is handled by Spring Boot: JdbcTemplate users
    // are created after migrations have run.
    public SigningKeyProvider(JdbcTemplate jdbc, UserServiceProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
    }

    public RSAKey loadOrCreate() {
        String configured = properties.jwt().privateKey();
        if (configured != null && !configured.isBlank()) {
            return toJwk(configured);
        }
        jdbc.update("INSERT INTO signing_keys (id, private_key) VALUES (1, ?) ON CONFLICT (id) DO NOTHING",
                generate());
        return toJwk(jdbc.queryForObject("SELECT private_key FROM signing_keys WHERE id = 1", String.class));
    }

    static String generate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair pair = generator.generateKeyPair();
            return Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded());
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Cannot generate an RSA key", ex);
        }
    }

    static RSAKey toJwk(String base64Pkcs8) {
        try {
            String body = base64Pkcs8.replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", "");
            KeyFactory factory = KeyFactory.getInstance("RSA");
            RSAPrivateCrtKey privateKey = (RSAPrivateCrtKey) factory
                    .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(body)));
            RSAPublicKey publicKey = (RSAPublicKey) factory.generatePublic(
                    new RSAPublicKeySpec(privateKey.getModulus(), privateKey.getPublicExponent()));
            return new RSAKey.Builder(publicKey)
                    .privateKey(privateKey)
                    .keyUse(KeyUse.SIGNATURE)
                    .algorithm(JWSAlgorithm.RS256)
                    .keyIDFromThumbprint()
                    .build();
        } catch (GeneralSecurityException | IllegalArgumentException | JOSEException ex) {
            throw new IllegalStateException("JWT private key is not a base64 PKCS#8 RSA key", ex);
        }
    }
}
