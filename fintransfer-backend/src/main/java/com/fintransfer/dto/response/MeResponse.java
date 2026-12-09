package com.fintransfer.dto.response;

import com.fintransfer.enums.UserRole;

public record MeResponse(String email, UserRole role, Long customerId) {
}
