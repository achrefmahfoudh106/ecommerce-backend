package com.ecommerce.backend.service;

import com.ecommerce.backend.dto.CartItemRequest;
import com.ecommerce.backend.dto.CartResponse;
import com.ecommerce.backend.entity.Cart;
import com.ecommerce.backend.entity.CartItem;
import com.ecommerce.backend.entity.Product;
import com.ecommerce.backend.exception.ConflictException;
import com.ecommerce.backend.exception.ErrorCode;
import com.ecommerce.backend.exception.InvalidRequestException;
import com.ecommerce.backend.exception.ResourceNotFoundException;
import com.ecommerce.backend.mapper.CartMapper;
import com.ecommerce.backend.repository.CartRepository;
import com.ecommerce.backend.repository.ProductRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Every modification locks the cart first and the products second, always in that order.
 */
@Service
@Transactional(readOnly = true)
public class CartService {

    private final CartRepository cartRepository;
    private final ProductRepository productRepository;

    public CartService(CartRepository cartRepository, ProductRepository productRepository) {
        this.cartRepository = cartRepository;
        this.productRepository = productRepository;
    }

    @Transactional
    public CartResponse create() {
        return CartMapper.toResponse(cartRepository.save(new Cart()));
    }

    public CartResponse get(UUID cartId) {
        return cartRepository.findWithItemsById(cartId)
                .map(CartMapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Cart", cartId));
    }

    @Transactional
    public CartResponse addItem(UUID cartId, CartItemRequest request) {
        return addItems(cartId, List.of(request));
    }

    /** Adds all the items or none. Several lines for the same product are summed. */
    @Transactional
    public CartResponse addItems(UUID cartId, List<CartItemRequest> requests) {
        Map<UUID, Long> quantities = sumQuantitiesByProduct(requests);
        Cart cart = findCartForUpdate(cartId);
        List<Product> products = findProductsWithStockLock(quantities.keySet());

        for (Product product : products) {
            requireStock(product, quantityInCart(cart, product) + quantities.get(product.getId()));
        }
        for (Product product : products) {
            cart.addProduct(product, Math.toIntExact(quantities.get(product.getId())));
        }
        return CartMapper.toResponse(cart);
    }

    @Transactional
    public CartResponse updateQuantity(UUID cartId, UUID productId, int quantity) {
        requirePositive(quantity);
        Cart cart = findCartForUpdate(cartId);
        CartItem item = findItem(cart, productId);
        Product product = findProductsWithStockLock(Set.of(productId)).getFirst();
        requireStock(product, quantity);
        cart.changeQuantity(item, quantity);
        return CartMapper.toResponse(cart);
    }

    @Transactional
    public void removeItem(UUID cartId, UUID productId) {
        Cart cart = findCartForUpdate(cartId);
        cart.removeItem(findItem(cart, productId));
    }

    @Transactional
    public void delete(UUID cartId) {
        cartRepository.delete(findCartForUpdate(cartId));
    }

    private static Map<UUID, Long> sumQuantitiesByProduct(List<CartItemRequest> requests) {
        Map<UUID, Long> quantities = new LinkedHashMap<>();
        for (CartItemRequest request : requests) {
            requirePositive(request.quantity());
            quantities.merge(request.productId(), request.quantity().longValue(), Long::sum);
        }
        return quantities;
    }

    private static long quantityInCart(Cart cart, Product product) {
        return cart.findItem(product.getId()).map(CartItem::getQuantity).orElse(0);
    }

    private static void requirePositive(int quantity) {
        if (quantity <= 0) {
            throw new InvalidRequestException(ErrorCode.INVALID_QUANTITY, "Quantity must be strictly positive");
        }
    }

    private static void requireStock(Product product, long requestedQuantity) {
        if (requestedQuantity > product.getStockQuantity()) {
            throw new ConflictException(ErrorCode.INSUFFICIENT_STOCK,
                    "Insufficient stock for product %s: requested %d, available %d"
                            .formatted(product.getId(), requestedQuantity, product.getStockQuantity()));
        }
    }

    private Cart findCartForUpdate(UUID cartId) {
        return cartRepository.findByIdForUpdate(cartId)
                .orElseThrow(() -> new ResourceNotFoundException("Cart", cartId));
    }

    private static CartItem findItem(Cart cart, UUID productId) {
        return cart.findItem(productId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Product %s is not in cart %s".formatted(productId, cart.getId())));
    }

    private List<Product> findProductsWithStockLock(Set<UUID> productIds) {
        List<Product> products = productRepository.findAllByIdWithStockLock(productIds);
        if (products.size() < productIds.size()) {
            Set<UUID> foundIds = products.stream().map(Product::getId).collect(Collectors.toSet());
            String missingIds = productIds.stream()
                    .filter(id -> !foundIds.contains(id))
                    .map(UUID::toString)
                    .collect(Collectors.joining(", "));
            throw new ResourceNotFoundException("Product", missingIds);
        }
        return products;
    }
}
