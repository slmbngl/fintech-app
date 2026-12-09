package com.fintransfer.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(description = "Optional details of a reversal")
public record ReversalRequest(
        @Schema(description = "Why the transaction is reversed", example = "Sent to the wrong account", nullable = true)
        @Size(max = 255) String description) {
}
