package com.ecommerce.backend.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.http.MediaType.TEXT_PLAIN;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ecommerce.backend.config.JacksonConfig;
import com.ecommerce.backend.dto.CategorySummary;
import com.ecommerce.backend.dto.ProductRequest;
import com.ecommerce.backend.dto.ProductResponse;
import com.ecommerce.backend.exception.ConflictException;
import com.ecommerce.backend.exception.ErrorCode;
import com.ecommerce.backend.service.ProductService;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ProductController.class)
@Import(JacksonConfig.class)
class ProductControllerTest {

    private static final UUID ID = UUID.randomUUID();
    private static final String VALID_BODY = """
            {"name": "Laptop", "price": 999.99, "stockQuantity": 5}""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductService productService;

    @Test
    void createReturns201WithProduct() throws Exception {
        UUID categoryId = UUID.randomUUID();
        when(productService.create(new ProductRequest("Laptop", new BigDecimal("999.99"), 5)))
                .thenReturn(new ProductResponse(ID, "Laptop", new BigDecimal("999.99"), 5,
                        List.of(new CategorySummary(categoryId, "Computers"))));

        mockMvc.perform(post("/api/products").contentType(APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/products/" + ID)))
                .andExpect(jsonPath("$.id").value(ID.toString()))
                .andExpect(jsonPath("$.price").value(999.99))
                .andExpect(jsonPath("$.stockQuantity").value(5))
                .andExpect(jsonPath("$.categories[0].name").value("Computers"));
    }

    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource({
        "price, 0", "price, -1", "price, 1.001", "price, 10000000000", "price, null",
        "stockQuantity, -1", "stockQuantity, null", "name, null", "name, '\"\"'"
    })
    void createRejectsInvalidField(String field, String value) throws Exception {
        String body = """
                {"name": %s, "price": %s, "stockQuantity": %s}""".formatted(
                field.equals("name") ? value : "\"Laptop\"",
                field.equals("price") ? value : "10",
                field.equals("stockQuantity") ? value : "1");

        mockMvc.perform(post("/api/products").contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.violations[0].field").value(field));
        verifyNoInteractions(productService);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "", "{", "[]",
        "{\"name\": \"Laptop\", \"price\": 10, \"stockQuantity\": 1} trailing",
        "{\"name\": \"Laptop\", \"price\": \"abc\", \"stockQuantity\": 1}",
        "{\"name\": \"Laptop\", \"price\": 10, \"stockQuantity\": 1.9}",
        "{\"name\": \"Laptop\", \"price\": 10, \"stockQuantity\": 99999999999}"
    })
    void unreadableBodyReturns400WithoutParserDetails(String body) throws Exception {
        mockMvc.perform(post("/api/products").contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
                .andExpect(content().string(not(containsString("jackson"))));
        verifyNoInteractions(productService);
    }

    @Test
    void oversizedBodyIsRejected() throws Exception {
        String body = "{\"name\": \"" + "x".repeat(300_000) + "\", \"price\": 1, \"stockQuantity\": 1}";

        mockMvc.perform(post("/api/products").contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void deletingProductInCartReturns409() throws Exception {
        doThrow(new ConflictException(ErrorCode.PRODUCT_IN_USE, "In use")).when(productService).delete(ID);

        mockMvc.perform(delete("/api/products/{id}", ID))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_IN_USE"));
    }

    @Test
    void constraintViolationReturns409WithoutSqlDetails() throws Exception {
        doThrow(new DataIntegrityViolationException("could not execute statement [fk_cart_items_product]"))
                .when(productService).delete(ID);

        mockMvc.perform(delete("/api/products/{id}", ID))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DATA_CONFLICT"))
                .andExpect(content().string(not(containsString("fk_cart_items_product"))));
    }

    @Test
    void lockTimeoutReturns409() throws Exception {
        when(productService.update(eq(ID), any())).thenThrow(new CannotAcquireLockException("lock timeout"));

        mockMvc.perform(put("/api/products/{id}", ID).contentType(APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENT_MODIFICATION"));
    }

    @Test
    void unexpectedErrorReturns500WithoutDetails() throws Exception {
        when(productService.get(ID)).thenThrow(new IllegalStateException("password=secret"));

        mockMvc.perform(get("/api/products/{id}", ID))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(content().string(not(containsString("secret"))));
    }

    @Test
    void frameworkErrorsUseTheSameBody() throws Exception {
        mockMvc.perform(patch("/api/products/{id}", ID))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().exists("Allow"))
                .andExpect(jsonPath("$.code").value("REQUEST_REJECTED"));
        mockMvc.perform(post("/api/products").contentType(TEXT_PLAIN).content("x"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("REQUEST_REJECTED"));
        mockMvc.perform(get("/api/unknown"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }
}
