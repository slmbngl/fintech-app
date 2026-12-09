package com.fintransfer.dto.response;

import com.fintransfer.enums.AccountStatus;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Minimal, non-sensitive view of any account so a customer can pick a transfer recipient")
public record AccountLookupResponse(
        Long id,
        String accountNumber,
        @Schema(description = "Owner name with the surname shortened, e.g. 'Ayse Y.'", example = "Ayse Y.") String ownerName,
        AccountStatus status) {
}
