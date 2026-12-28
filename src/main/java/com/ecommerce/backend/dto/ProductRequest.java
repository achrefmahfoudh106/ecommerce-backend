package com.ecommerce.backend.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record ProductRequest(
        @NotBlank @Size(max = 255)
        @Pattern(regexp = TextRules.NO_NULL_CHARACTER, message = TextRules.NO_NULL_CHARACTER_MESSAGE)
        String name,

        @NotNull @Positive @Digits(integer = 10, fraction = 2)
        BigDecimal price,

        @NotNull @PositiveOrZero
        Integer stockQuantity) {
}
