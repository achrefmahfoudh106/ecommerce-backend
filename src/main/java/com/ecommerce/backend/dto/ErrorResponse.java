package com.ecommerce.backend.dto;

import com.ecommerce.backend.exception.ErrorCode;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

public record ErrorResponse(
        Instant timestamp,
        int status,
        ErrorCode code,
        @Schema(example = "Request validation failed") String message,
        @Schema(example = "/api/products") String path,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<FieldViolation> violations) {

    public record FieldViolation(String field, String message) {
    }
}
