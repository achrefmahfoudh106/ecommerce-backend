package com.ecommerce.backend.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record ProductResponse(
        UUID id,
        @Schema(example = "Laptop") String name,
        @Schema(example = "999.90") BigDecimal price,
        @Schema(example = "10") Integer stockQuantity,
        List<CategorySummary> categories) {
}
