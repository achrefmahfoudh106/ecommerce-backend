package com.ecommerce.backend.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record ProductResponse(
        UUID id,
        String name,
        BigDecimal price,
        Integer stockQuantity,
        List<CategorySummary> categories) {
}
