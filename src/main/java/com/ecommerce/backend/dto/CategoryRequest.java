package com.ecommerce.backend.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

@Schema(example = """
        {"name": "Books", "description": "Printed and digital books"}""")
public record CategoryRequest(
        @NotNull @Size(max = 100)
        @Pattern(regexp = TextRules.VISIBLE, message = TextRules.VISIBLE_MESSAGE)
        @Pattern(regexp = TextRules.STORABLE, message = TextRules.STORABLE_MESSAGE)
        String name,

        @Size(max = 1000)
        @Pattern(regexp = TextRules.STORABLE, message = TextRules.STORABLE_MESSAGE)
        String description,

        UUID parentId) {
}
