package com.fintransfer.dto.response;

import java.time.Instant;

import com.fintransfer.enums.UserRole;

public record LoginResponse(
        String token,
        String tokenType,
        Instant expiresAt,
        String email,
        UserRole role,
        Long customerId) {
}
