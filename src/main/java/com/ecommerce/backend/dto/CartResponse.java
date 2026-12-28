package com.ecommerce.backend.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record CartResponse(
        UUID id,
        Instant createdAt,
        Instant updatedAt,
        List<CartItemResponse> items,
        BigDecimal total) {
}
