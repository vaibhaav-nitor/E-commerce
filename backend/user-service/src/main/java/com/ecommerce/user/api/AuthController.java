package com.ecommerce.user.api;

import com.ecommerce.platform.web.ApiException;
import com.ecommerce.user.api.UserDtos.LoginRequest;
import com.ecommerce.user.api.UserDtos.TokenResponse;
import com.ecommerce.user.api.UserDtos.UserResponse;
import com.ecommerce.user.config.UserServiceProperties;
import com.ecommerce.user.service.UserAccountService;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AuthController {

    private final UserAccountService accounts;
    private final UserServiceProperties properties;
    private final RSAKey signingKey;

    public AuthController(UserAccountService accounts, UserServiceProperties properties, RSAKey signingKey) {
        this.accounts = accounts;
        this.properties = properties;
        this.signingKey = signingKey;
    }

    @PostMapping("/api/v1/auth/login")
    TokenResponse login(@Valid @RequestBody LoginRequest request) {
        if (!properties.jwt().localIssuer()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "LOCAL_LOGIN_DISABLED",
                    "Local login is disabled; obtain a token from the identity provider");
        }
        UserAccountService.LoginResult result = accounts.login(request);
        return new TokenResponse(result.token().value(), "Bearer", result.token().expiresInSeconds(),
                UserResponse.from(result.user()));
    }

    /** Public keys only. */
    @GetMapping("/.well-known/jwks.json")
    Map<String, Object> jwks() {
        return new JWKSet(signingKey.toPublicJWK()).toJSONObject();
    }
}
