package com.fintransfer.security;

import java.util.Optional;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** Reads the identity of the caller from the validated JWT. */
public final class CurrentUser {

    private CurrentUser() {
    }

    public static Optional<Jwt> jwt() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken token) {
            return Optional.of(token.getToken());
        }
        return Optional.empty();
    }

    public static boolean isManager() {
        return jwt().map(j -> "MANAGER".equals(j.getClaimAsString("role"))).orElse(false);
    }

    /** Id of the customer the caller is, or empty for managers / anonymous callers. */
    public static Optional<Long> customerId() {
        return jwt().map(j -> j.getClaim("customerId")).map(value -> {
            if (value instanceof Number number) {
                return number.longValue();
            }
            return Long.valueOf(String.valueOf(value));
        });
    }
}
