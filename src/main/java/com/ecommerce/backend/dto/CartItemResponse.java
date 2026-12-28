package com.ecommerce.backend.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.UUID;

public record CartItemResponse(
        UUID productId,
        @Schema(example = "Laptop") String productName,
        @Schema(example = "1100.00") BigDecimal currentPrice,
        @Schema(example = "999.90") BigDecimal unitPrice,
        @Schema(example = "2") Integer quantity,
        @Schema(example = "1999.80") BigDecimal subtotal) {
}
