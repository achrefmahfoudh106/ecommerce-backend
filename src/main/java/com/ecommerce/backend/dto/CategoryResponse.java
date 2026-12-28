package com.ecommerce.backend.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

public record CategoryResponse(
        UUID id,
        @Schema(example = "Books") String name,
        @Schema(example = "Printed and digital books") String description,
        UUID parentId) {
}
