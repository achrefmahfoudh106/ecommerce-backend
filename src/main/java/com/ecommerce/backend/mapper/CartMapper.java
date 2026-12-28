package com.ecommerce.backend.mapper;

import com.ecommerce.backend.dto.CartItemResponse;
import com.ecommerce.backend.dto.CartResponse;
import com.ecommerce.backend.entity.Cart;
import com.ecommerce.backend.entity.CartItem;
import com.ecommerce.backend.entity.Product;
import java.util.Comparator;
import java.util.List;

public final class CartMapper {

    private CartMapper() {
    }

    public static CartResponse toResponse(Cart cart) {
        List<CartItemResponse> items = cart.getItems().stream()
                .map(CartMapper::toItemResponse)
                .sorted(Comparator.comparing(CartItemResponse::productName)
                        .thenComparing(CartItemResponse::productId))
                .toList();
        return new CartResponse(
                cart.getId(), cart.getCreatedAt(), cart.getUpdatedAt(), items, cart.calculateTotal());
    }

    private static CartItemResponse toItemResponse(CartItem item) {
        Product product = item.getProduct();
        return new CartItemResponse(
                product.getId(),
                product.getName(),
                product.getPrice(),
                item.getUnitPrice(),
                item.getQuantity(),
                item.calculateSubtotal());
    }
}
