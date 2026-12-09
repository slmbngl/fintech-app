package com.fintransfer.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "Creates a customer together with the customer's login (email + password)")
public record RegisterCustomerRequest(
        @Schema(example = "Ayse") @NotBlank @Size(max = 100) String firstName,
        @Schema(example = "Yilmaz") @NotBlank @Size(max = 100) String lastName,
        @Schema(example = "ayse.yilmaz@example.com") @NotBlank @Email @Size(max = 255) String email,
        @Schema(example = "+905551112233", nullable = true)
        @Pattern(regexp = "^[+0-9 ()-]{7,30}$", message = "must be a valid phone number") String phone,
        @Schema(description = "Initial login password (8-72 characters)", example = "Sifre1234")
        @NotBlank @Size(min = 8, max = 72) String password) {
}
