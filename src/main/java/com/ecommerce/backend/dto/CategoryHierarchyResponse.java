package com.ecommerce.backend.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

public record CategoryHierarchyResponse(
        UUID id,
        @Schema(example = "Books") String name,
        @Schema(example = "Printed and digital books") String description,
        List<CategoryHierarchyResponse> children,

        @Schema(description =
                "True when deeper levels were left out. Request the hierarchy of this category to get them.")
        boolean truncated) {
}
