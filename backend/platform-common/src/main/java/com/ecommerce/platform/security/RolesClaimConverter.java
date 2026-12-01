package com.ecommerce.platform.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Maps roles to {@code ROLE_*} authorities. Understands both the local issuer's {@code roles}
 * claim and Keycloak's {@code realm_access.roles}.
 */
public class RolesClaimConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

    private static final Set<String> KNOWN_ROLES = Set.of("CUSTOMER", "ADMIN");

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        Set<String> roles = new LinkedHashSet<>();
        addAll(roles, jwt.getClaims().get("roles"));
        if (jwt.getClaims().get("realm_access") instanceof Map<?, ?> realmAccess) {
            addAll(roles, realmAccess.get("roles"));
        }
        List<GrantedAuthority> authorities = new ArrayList<>();
        roles.stream().filter(KNOWN_ROLES::contains)
                .forEach(role -> authorities.add(new SimpleGrantedAuthority("ROLE_" + role)));
        return authorities;
    }

    private static void addAll(Set<String> target, Object claim) {
        if (claim instanceof Collection<?> values) {
            values.forEach(value -> target.add(String.valueOf(value)));
        }
    }
}
