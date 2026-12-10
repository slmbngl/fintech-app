package com.fintransfer.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Sets a new password with the token from the reset link")
public record ResetPasswordRequest(
        @Schema(description = "The 'token' query parameter of the reset link") @NotBlank @Size(max = 200) String token,
        @Schema(example = "YeniSifre123") @NotBlank @Size(min = 8, max = 72) String newPassword,
        @Schema(description = "Last 4 digits of the customer's phone number. Required for customers who have a "
                + "phone number on file; ignored for account managers.", example = "4567")
        @Size(max = 10) String phoneLast4) {
}