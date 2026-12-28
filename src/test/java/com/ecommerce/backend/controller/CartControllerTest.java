package com.ecommerce.backend.controller;

import static org.hamcrest.Matchers.endsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ecommerce.backend.dto.CartItemRequest;
import com.ecommerce.backend.dto.CartItemResponse;
import com.ecommerce.backend.dto.CartResponse;
import com.ecommerce.backend.exception.ConflictException;
import com.ecommerce.backend.exception.ErrorCode;
import com.ecommerce.backend.service.CartService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(CartController.class)
class CartControllerTest {

    private static final UUID CART_ID = UUID.randomUUID();
    private static final UUID PRODUCT_ID = UUID.randomUUID();
    private static final Instant CREATED_AT = Instant.parse("2025-01-01T10:00:00Z");
    private static final CartResponse CART = new CartResponse(CART_ID, CREATED_AT, CREATED_AT.plusSeconds(60),
            List.of(new CartItemResponse(PRODUCT_ID, "Mouse",
                    new BigDecimal("25.00"), new BigDecimal("19.90"), 2, new BigDecimal("39.80"))),
            new BigDecimal("39.80"));

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CartService cartService;

    @Test
    void createReturns201WithLocation() throws Exception {
        when(cartService.create()).thenReturn(CART);

        mockMvc.perform(post("/api/carts"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/carts/" + CART_ID)));
    }

    @Test
    void getReturnsItemsSnapshotAndTotal() throws Exception {
        when(cartService.get(CART_ID)).thenReturn(CART);

        mockMvc.perform(get("/api/carts/{id}", CART_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(CART_ID.toString()))
                .andExpect(jsonPath("$.createdAt").value("2025-01-01T10:00:00Z"))
                .andExpect(jsonPath("$.updatedAt").value("2025-01-01T10:01:00Z"))
                .andExpect(jsonPath("$.items[0].productId").value(PRODUCT_ID.toString()))
                .andExpect(jsonPath("$.items[0].productName").value("Mouse"))
                .andExpect(jsonPath("$.items[0].currentPrice").value(25.00))
                .andExpect(jsonPath("$.items[0].unitPrice").value(19.90))
                .andExpect(jsonPath("$.items[0].quantity").value(2))
                .andExpect(jsonPath("$.items[0].subtotal").value(39.80))
                .andExpect(jsonPath("$.total").value(39.80));
    }

    @Test
    void addItemReturnsUpdatedCart() throws Exception {
        when(cartService.addItem(CART_ID, new CartItemRequest(PRODUCT_ID, 2))).thenReturn(CART);

        mockMvc.perform(post("/api/carts/{id}/items", CART_ID).contentType(APPLICATION_JSON).content(line(2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(39.80));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"quantity\": 1}", "{\"productId\": \"6f1c1f0e-6b0e-4d3c-9d55-0c5a7a2f0a11\"}",
        "{\"productId\": \"6f1c1f0e-6b0e-4d3c-9d55-0c5a7a2f0a11\", \"quantity\": 0}"})
    void addItemRejectsIncompleteOrInvalidLine(String body) throws Exception {
        mockMvc.perform(post("/api/carts/{id}/items", CART_ID).contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        verifyNoInteractions(cartService);
    }

    @Test
    void insufficientStockReturns409() throws Exception {
        when(cartService.addItem(eq(CART_ID), any()))
                .thenThrow(new ConflictException(ErrorCode.INSUFFICIENT_STOCK, "Insufficient stock"));

        mockMvc.perform(post("/api/carts/{id}/items", CART_ID).contentType(APPLICATION_JSON).content(line(2)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
    }

    @Test
    void bulkAddAcceptsOneHundredLines() throws Exception {
        when(cartService.addItems(eq(CART_ID), any())).thenReturn(CART);

        mockMvc.perform(post("/api/carts/{id}/items/bulk", CART_ID)
                        .contentType(APPLICATION_JSON).content(bulk(line(1), 100)))
                .andExpect(status().isOk());
    }

    @Test
    void bulkAddRejectsMoreThanOneHundredLines() throws Exception {
        assertBulkRejected(bulk(line(1), 101), "items");
    }

    @Test
    void bulkAddRejectsEmptyList() throws Exception {
        assertBulkRejected("{\"items\": []}", "items");
    }

    @Test
    void bulkAddLocatesInvalidLine() throws Exception {
        assertBulkRejected("{\"items\": [%s, %s]}".formatted(line(1), line(-1)), "items[1].quantity");
    }

    @Test
    void bulkAddRejectsNullLine() throws Exception {
        assertBulkRejected("{\"items\": [null]}", "items[0]");
    }

    @Test
    void updateQuantityReturnsCart() throws Exception {
        when(cartService.updateQuantity(CART_ID, PRODUCT_ID, 2)).thenReturn(CART);

        mockMvc.perform(put("/api/carts/{c}/items/{p}", CART_ID, PRODUCT_ID)
                        .contentType(APPLICATION_JSON).content("{\"quantity\": 2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].quantity").value(2));
    }

    @Test
    void updateQuantityRejectsZero() throws Exception {
        mockMvc.perform(put("/api/carts/{c}/items/{p}", CART_ID, PRODUCT_ID)
                        .contentType(APPLICATION_JSON).content("{\"quantity\": 0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].field").value("quantity"));
    }

    @Test
    void removeItemReturns204() throws Exception {
        mockMvc.perform(delete("/api/carts/{c}/items/{p}", CART_ID, PRODUCT_ID)).andExpect(status().isNoContent());

        verify(cartService).removeItem(CART_ID, PRODUCT_ID);
    }

    @Test
    void deleteReturns204() throws Exception {
        mockMvc.perform(delete("/api/carts/{id}", CART_ID)).andExpect(status().isNoContent());

        verify(cartService).delete(CART_ID);
    }

    private void assertBulkRejected(String body, String field) throws Exception {
        mockMvc.perform(post("/api/carts/{id}/items/bulk", CART_ID).contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.violations[0].field").value(field));
        verifyNoInteractions(cartService);
    }

    private static String line(int quantity) {
        return """
                {"productId": "%s", "quantity": %d}""".formatted(PRODUCT_ID, quantity);
    }

    private static String bulk(String line, int count) {
        return "{\"items\": [%s]}".formatted(String.join(",", Collections.nCopies(count, line)));
    }
}
