package com.ecommerce.platform.security;

import com.ecommerce.platform.web.ApiException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** The authenticated caller. */
public record CurrentUser(UUID id, boolean admin) {

    public static CurrentUser from(JwtAuthenticationToken authentication) {
        if (authentication == null) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Authentication is required");
        }
        UUID id;
        try {
            id = UUID.fromString(authentication.getToken().getSubject());
        } catch (IllegalArgumentException | NullPointerException invalid) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Token subject is not a user id");
        }
        boolean admin = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch("ROLE_ADMIN"::equals);
        return new CurrentUser(id, admin);
    }

    /** Reports "not found" rather than "forbidden" so that ids of other users cannot be probed. */
    public void requireOwnerOrAdmin(UUID ownerId, String resource) {
        if (!admin && !id.equals(ownerId)) {
            throw ApiException.notFound(resource);
        }
    }
}
