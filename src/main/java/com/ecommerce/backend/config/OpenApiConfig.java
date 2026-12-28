package com.ecommerce.backend.config;

import com.ecommerce.backend.dto.ErrorResponse;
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
import java.util.List;
import java.util.Objects;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI ecommerceOpenApi() {
        return new OpenAPI().info(new Info()
                .title("E-commerce API")
                .description("Product catalog and shopping carts")
                .version("1.0.0"));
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
            if (status.startsWith("4")) {
                response.setContent(errorContent());
            }
        });
    }

    private static Content errorContent() {
        Schema<?> schema = new Schema<>().$ref("#/components/schemas/ErrorResponse");
        return new Content().addMediaType("application/json", new MediaType().schema(schema));
    }
}
