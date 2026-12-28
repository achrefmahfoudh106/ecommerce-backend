package com.ecommerce.backend.config;

import com.fasterxml.jackson.core.StreamReadConstraints;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class JacksonConfig {

    private static final long MAX_REQUEST_BODY_BYTES = 256 * 1024L;

    /**
     * Tomcat only limits form posts, so the size of JSON bodies is capped while they are parsed.
     */
    @Bean
    Jackson2ObjectMapperBuilderCustomizer requestBodyLimit() {
        StreamReadConstraints constraints = StreamReadConstraints.builder()
                .maxDocumentLength(MAX_REQUEST_BODY_BYTES)
                .build();
        return builder -> builder.postConfigurer(
                objectMapper -> objectMapper.getFactory().setStreamReadConstraints(constraints));
    }
}
