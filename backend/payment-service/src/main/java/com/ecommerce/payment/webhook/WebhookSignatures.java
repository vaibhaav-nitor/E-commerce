package com.ecommerce.payment.webhook;

import com.ecommerce.payment.config.PaymentServiceProperties;
import com.ecommerce.platform.web.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Header format {@code t=<unix seconds>,v1=<hex HMAC-SHA256 of "t.body">}. The signed timestamp
 * limits how long a captured request can be replayed.
 */
@Component
public class WebhookSignatures {

    public static final String HEADER = "X-Mock-Signature";

    private final byte[] secret;
    private final Duration tolerance;
    private final Clock clock;

    @Autowired
    public WebhookSignatures(PaymentServiceProperties properties) {
        this(properties.webhookSecret(), properties.webhookTolerance(), Clock.systemUTC());
    }

    WebhookSignatures(String secret, Duration tolerance, Clock clock) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.tolerance = tolerance;
        this.clock = clock;
    }

    public String sign(String body) {
        long timestamp = clock.instant().getEpochSecond();
        return "t=" + timestamp + ",v1=" + hmac(timestamp + "." + body);
    }

    public void verify(String header, String body) {
        if (header == null) {
            throw invalid("Missing webhook signature");
        }
        Long timestamp = null;
        String signature = null;
        for (String part : header.split(",")) {
            if (part.startsWith("t=")) {
                timestamp = parse(part.substring(2));
            } else if (part.startsWith("v1=")) {
                signature = part.substring(3);
            }
        }
        if (timestamp == null || signature == null) {
            throw invalid("Malformed webhook signature");
        }
        byte[] expected = hmac(timestamp + "." + body).getBytes(StandardCharsets.UTF_8);
        // Constant-time comparison.
        if (!MessageDigest.isEqual(expected, signature.getBytes(StandardCharsets.UTF_8))) {
            throw invalid("Webhook signature does not match");
        }
        long age = Math.abs(clock.instant().getEpochSecond() - timestamp);
        if (age > tolerance.toSeconds()) {
            throw invalid("Webhook signature has expired");
        }
    }

    private static Long parse(String value) {
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException ex) {
            throw invalid("Malformed webhook signature");
        }
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_SIGNATURE", message);
    }

    private String hmac(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException | InvalidKeyException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
