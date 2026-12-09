package com.fintransfer.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "Full replacement of a customer's editable data")
public record UpdateCustomerRequest(
        @Schema(example = "Ayşe") @NotBlank @Size(max = 100) String firstName,
        @Schema(example = "Demir") @NotBlank @Size(max = 100) String lastName,
        @Schema(example = "ayse.demir@example.com") @NotBlank @Email @Size(max = 255) String email,
        @Schema(example = "+905551112233", nullable = true)
        @Pattern(regexp = "^[+0-9 ()-]{7,30}$", message = "must be a valid phone number") String phone) {
}
