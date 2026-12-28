package com.ecommerce.backend.controller;

import com.ecommerce.backend.dto.BulkCartItemsRequest;
import com.ecommerce.backend.dto.CartItemRequest;
import com.ecommerce.backend.dto.CartResponse;
import com.ecommerce.backend.dto.UpdateQuantityRequest;
import com.ecommerce.backend.service.CartService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/carts")
@Tag(name = "Carts")
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create an empty cart")
    public ResponseEntity<CartResponse> create() {
        CartResponse cart = cartService.create();
        return ResponseEntity.created(Locations.ofCreated(cart.id())).body(cart);
    }

    @GetMapping("/{cartId}")
    @Operation(summary = "Get a cart with its items and total")
    public CartResponse get(@PathVariable UUID cartId) {
        return cartService.get(cartId);
    }

    @DeleteMapping("/{cartId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a cart and its items")
    public void delete(@PathVariable UUID cartId) {
        cartService.delete(cartId);
    }

    @PostMapping("/{cartId}/items")
    @ResponseStatus(HttpStatus.OK)
    @Operation(summary = "Add a product to a cart",
            description = "Increases the quantity when the product is already in the cart.")
    @ApiResponse(responseCode = "409", description = "INSUFFICIENT_STOCK: the total quantity exceeds the stock")
    public CartResponse addItem(@PathVariable UUID cartId, @Valid @RequestBody CartItemRequest request) {
        return cartService.addItem(cartId, request);
    }

    @PostMapping("/{cartId}/items/bulk")
    @ResponseStatus(HttpStatus.OK)
    @Operation(summary = "Add several products to a cart",
            description = "All items are added or none. Lines for the same product are summed.")
    @ApiResponse(responseCode = "409",
            description = "INSUFFICIENT_STOCK: at least one product is short, nothing was added")
    public CartResponse addItems(@PathVariable UUID cartId, @Valid @RequestBody BulkCartItemsRequest request) {
        return cartService.addItems(cartId, request.items());
    }

    @PutMapping("/{cartId}/items/{productId}")
    @ResponseStatus(HttpStatus.OK)
    @Operation(summary = "Set the quantity of a product already in the cart")
    @ApiResponse(responseCode = "409", description = "INSUFFICIENT_STOCK: the total quantity exceeds the stock")
    public CartResponse updateQuantity(@PathVariable UUID cartId, @PathVariable UUID productId,
            @Valid @RequestBody UpdateQuantityRequest request) {
        return cartService.updateQuantity(cartId, productId, request.quantity());
    }

    @DeleteMapping("/{cartId}/items/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove a product from a cart")
    public void removeItem(@PathVariable UUID cartId, @PathVariable UUID productId) {
        cartService.removeItem(cartId, productId);
    }
}
