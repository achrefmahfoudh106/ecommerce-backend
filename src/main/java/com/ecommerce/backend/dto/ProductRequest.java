package com.ecommerce.backend.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

@Schema(example = """
        {"name": "Laptop", "price": 999.90, "stockQuantity": 10}""")
public record ProductRequest(
        @NotNull @Size(max = 255)
        @Pattern(regexp = TextRules.VISIBLE, message = TextRules.VISIBLE_MESSAGE)
        @Pattern(regexp = TextRules.STORABLE, message = TextRules.STORABLE_MESSAGE)
        String name,

        @NotNull @Positive @Digits(integer = 10, fraction = 2)
        BigDecimal price,

        @NotNull @PositiveOrZero
        Integer stockQuantity) {
}
