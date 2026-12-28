package com.ecommerce.backend.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

public record CategorySummary(UUID id, @Schema(example = "Computers") String name) {
}
