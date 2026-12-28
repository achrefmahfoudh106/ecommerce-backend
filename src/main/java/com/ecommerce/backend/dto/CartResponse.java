package com.ecommerce.backend.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record CartResponse(
        UUID id,
        Instant createdAt,
        Instant updatedAt,
        List<CartItemResponse> items,
        @Schema(example = "1999.80") BigDecimal total) {
}
