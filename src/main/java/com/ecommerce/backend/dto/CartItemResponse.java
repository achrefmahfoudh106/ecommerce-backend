package com.ecommerce.backend.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record CartItemResponse(
        UUID productId,
        String productName,
        BigDecimal currentPrice,
        BigDecimal unitPrice,
        Integer quantity,
        BigDecimal subtotal) {
}
