package com.ecommerce.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record CategoryRequest(
        @NotBlank @Size(max = 100)
        @Pattern(regexp = TextRules.NO_NULL_CHARACTER, message = TextRules.NO_NULL_CHARACTER_MESSAGE)
        String name,

        @Size(max = 1000)
        @Pattern(regexp = TextRules.NO_NULL_CHARACTER, message = TextRules.NO_NULL_CHARACTER_MESSAGE)
        String description,

        UUID parentId) {
}
