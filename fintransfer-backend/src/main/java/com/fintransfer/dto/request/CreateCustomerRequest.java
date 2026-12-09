package com.fintransfer.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "Data needed to create a customer")
public record CreateCustomerRequest(
        @Schema(example = "Ayşe") @NotBlank @Size(max = 100) String firstName,
        @Schema(example = "Yılmaz") @NotBlank @Size(max = 100) String lastName,
        @Schema(example = "ayse.yilmaz@example.com") @NotBlank @Email @Size(max = 255) String email,
        @Schema(example = "+905551112233", nullable = true)
        @Pattern(regexp = "^[+0-9 ()-]{7,30}$", message = "must be a valid phone number") String phone) {
}
