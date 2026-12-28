package com.ecommerce.backend.config;

import com.ecommerce.backend.dto.ErrorResponse;
import com.ecommerce.backend.dto.ErrorResponse.FieldViolation;
import com.ecommerce.backend.exception.ErrorCode;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.tags.Tag;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    private static final Map<String, ErrorResponse> ERROR_EXAMPLES = Map.of(
            "400", example(400, ErrorCode.VALIDATION_FAILED, "Request validation failed",
                    new FieldViolation("name", "must not be blank")),
            "404", example(404, ErrorCode.RESOURCE_NOT_FOUND,
                    "Product not found: 3fa85f64-5717-4562-b3fc-2c963f66afa6"),
            "409", example(409, ErrorCode.DATA_CONFLICT, "The request conflicts with the current state of the data"));

    @Bean
    OpenAPI ecommerceOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("E-commerce API")
                        .description("Product catalog and shopping carts")
                        .version("1.0.0"))
                .addTagsItem(new Tag().name("Categories"))
                .addTagsItem(new Tag().name("Products"))
                .addTagsItem(new Tag().name("Carts"));
    }

    /** Conflicts are described on each endpoint. The other errors follow the same rules everywhere. */
    @Bean
    OpenApiCustomizer errorResponses() {
        return openApi -> {
            ModelConverters.getInstance(true).readAll(ErrorResponse.class).forEach(openApi.getComponents()::addSchemas);
            openApi.getPaths().values().stream()
                    .flatMap(path -> path.readOperations().stream())
                    .forEach(OpenApiConfig::describeErrors);
        };
    }

    private static void describeErrors(Operation operation) {
        ApiResponses responses = operation.getResponses();
        List<Parameter> parameters = Objects.requireNonNullElse(operation.getParameters(), List.of());
        if (!parameters.isEmpty() || operation.getRequestBody() != null) {
            responses.putIfAbsent("400", new ApiResponse().description("Invalid parameter or request body"));
        }
        if (parameters.stream().anyMatch(parameter -> "path".equals(parameter.getIn()))) {
            responses.putIfAbsent("404", new ApiResponse().description("A referenced resource does not exist"));
        }
        responses.forEach((status, response) -> {
            if (ERROR_EXAMPLES.containsKey(status)) {
                response.setContent(errorContent(ERROR_EXAMPLES.get(status)));
            }
        });
    }

    private static Content errorContent(ErrorResponse example) {
        Schema<?> schema = new Schema<>().$ref("#/components/schemas/ErrorResponse");
        return new Content().addMediaType("application/json", new MediaType().schema(schema).example(example));
    }

    private static ErrorResponse example(int status, ErrorCode code, String message, FieldViolation... violations) {
        return new ErrorResponse(Instant.parse("2026-01-15T10:00:00Z"), status, code, message, "/api/...",
                List.of(violations));
    }
}
