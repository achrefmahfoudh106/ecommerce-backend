package com.ecommerce.backend.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.UUID;

public record CartItemRequest(
        @NotNull UUID productId,
        @Schema(example = "2") @NotNull @Positive Integer quantity) {
}
