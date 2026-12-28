package com.ecommerce.backend.service;

import static com.ecommerce.backend.TestEntities.product;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.InstanceOfAssertFactories.type;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ecommerce.backend.TestEntities;
import com.ecommerce.backend.dto.CartItemRequest;
import com.ecommerce.backend.dto.CartItemResponse;
import com.ecommerce.backend.dto.CartResponse;
import com.ecommerce.backend.entity.Cart;
import com.ecommerce.backend.entity.CartItem;
import com.ecommerce.backend.entity.Product;
import com.ecommerce.backend.exception.ConflictException;
import com.ecommerce.backend.exception.ErrorCode;
import com.ecommerce.backend.exception.InvalidRequestException;
import com.ecommerce.backend.exception.ResourceNotFoundException;
import com.ecommerce.backend.repository.CartRepository;
import com.ecommerce.backend.repository.ProductRepository;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    private final Cart cart = TestEntities.cart();
    private final UUID cartId = cart.getId();
    private final Product laptop = product("Laptop", "999.99", 10);
    private final Product mouse = product("Mouse", "19.90", 50);

    @Mock
    private CartRepository cartRepository;

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private CartService cartService;

    @BeforeEach
    void stubExistingCartAndProducts() {
        lenient().when(cartRepository.findByIdForUpdate(cartId)).thenReturn(Optional.of(cart));
        lenient().when(productRepository.findAllByIdWithStockLock(anyCollection())).thenAnswer(call -> {
            Collection<UUID> ids = call.getArgument(0);
            return List.of(laptop, mouse).stream().filter(product -> ids.contains(product.getId())).toList();
        });
    }

    @Test
    void createsEmptyCartWithZeroTotal() {
        when(cartRepository.save(any())).thenAnswer(call -> TestEntities.withId(call.getArgument(0)));

        CartResponse response = cartService.create();

        assertThat(response.id()).isNotNull();
        assertThat(response.items()).isEmpty();
        assertThat(response.total()).isEqualByComparingTo("0");
        assertThat(response.createdAt()).isNotNull().isEqualTo(response.updatedAt());
    }

    @Test
    void returnsCartContents() {
        cart.addProduct(mouse, 2);
        when(cartRepository.findWithItemsById(cartId)).thenReturn(Optional.of(cart));

        CartResponse response = cartService.get(cartId);

        assertThat(response.items()).containsExactly(new CartItemResponse(mouse.getId(), "Mouse",
                new BigDecimal("19.90"), new BigDecimal("19.90"), 2, new BigDecimal("39.80")));
    }

    @Test
    void failsToReturnMissingCart() {
        assertThatThrownBy(() -> cartService.get(UUID.randomUUID())).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void addsProductWithItsCurrentPrice() {
        CartResponse response = cartService.addItem(cartId, item(laptop, 2));

        assertThat(response.items()).singleElement().satisfies(item -> {
            assertThat(item.productId()).isEqualTo(laptop.getId());
            assertThat(item.unitPrice()).isEqualByComparingTo("999.99");
            assertThat(item.quantity()).isEqualTo(2);
            assertThat(item.subtotal()).isEqualByComparingTo("1999.98");
        });
        assertThat(cart.getUpdatedAt()).isAfterOrEqualTo(cart.getCreatedAt());
    }

    @Test
    void sumsSubtotalsOfProductsWithDifferentPrices() {
        CartResponse response = cartService.addItems(cartId, List.of(item(laptop, 1), item(mouse, 3)));

        assertThat(response.items()).hasSize(2);
        assertThat(response.total()).isEqualTo(new BigDecimal("1059.69"));
    }

    @Test
    void computesTotalWithoutFloatingPointError() {
        laptop.update("Laptop", new BigDecimal("0.10"), 10);
        mouse.update("Mouse", new BigDecimal("0.20"), 10);

        CartResponse response = cartService.addItems(cartId, List.of(item(laptop, 1), item(mouse, 1)));

        assertThat(response.total()).isEqualTo(new BigDecimal("0.30"));
    }

    @Test
    void increasesQuantityWhenProductIsAlreadyInCart() {
        cart.addProduct(laptop, 3);

        CartResponse response = cartService.addItem(cartId, item(laptop, 4));

        assertThat(response.items()).singleElement()
                .extracting(CartItemResponse::quantity).isEqualTo(7);
    }

    @Test
    void sumsDuplicateProductsOfBulkRequest() {
        CartResponse response = cartService.addItems(cartId, List.of(item(laptop, 2), item(mouse, 1), item(laptop, 3)));

        assertThat(response.items()).extracting(CartItemResponse::productName, CartItemResponse::quantity)
                .containsExactly(tuple("Laptop", 5),
                        tuple("Mouse", 1));
    }

    @Test
    void keepsCapturedPriceAfterProductPriceChange() {
        cart.addProduct(laptop, 1);
        laptop.update("Laptop", new BigDecimal("1200.00"), 10);

        CartResponse response = cartService.addItem(cartId, item(laptop, 1));

        assertThat(response.items()).singleElement().satisfies(item -> {
            assertThat(item.unitPrice()).isEqualByComparingTo("999.99");
            assertThat(item.currentPrice()).isEqualByComparingTo("1200.00");
        });
        assertThat(response.total()).isEqualByComparingTo("1999.98");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void refusesNonPositiveQuantities(int quantity) {
        cart.addProduct(laptop, 1);

        assertThatThrownBy(() -> cartService.addItem(cartId, item(laptop, quantity)))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> cartService.updateQuantity(cartId, laptop.getId(), quantity))
                .isInstanceOf(InvalidRequestException.class);
        assertThat(quantityOf(laptop)).isEqualTo(1);
    }

    @Test
    void failsToModifyMissingCart() {
        UUID missingId = UUID.randomUUID();

        assertThatThrownBy(() -> cartService.addItem(missingId, item(laptop, 1)))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> cartService.updateQuantity(missingId, laptop.getId(), 1))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> cartService.removeItem(missingId, laptop.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> cartService.delete(missingId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void namesOnlyTheMissingProductsAndAddsNothing() {
        UUID missingId = UUID.randomUUID();

        assertThatThrownBy(() -> cartService.addItems(
                cartId, List.of(item(laptop, 1), new CartItemRequest(missingId, 1))))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Product not found: " + missingId);
        assertThat(cart.getItems()).isEmpty();
    }

    @Test
    void acceptsQuantityEqualToStockAndRefusesOneMore() {
        cartService.addItem(cartId, item(laptop, 10));

        assertInsufficientStock(() -> cartService.addItem(cartId, item(laptop, 1)));
        assertThat(quantityOf(laptop)).isEqualTo(10);
    }

    @Test
    void countsQuantityAlreadyInCartAgainstStock() {
        cart.addProduct(laptop, 7);

        assertInsufficientStock(() -> cartService.addItem(cartId, item(laptop, 4)));
        assertThat(quantityOf(laptop)).isEqualTo(7);
    }

    @Test
    void countsDuplicateBulkLinesTogetherAgainstStock() {
        assertInsufficientStock(() -> cartService.addItems(cartId, List.of(item(laptop, 6), item(laptop, 5))));
    }

    @Test
    void doesNotOverflowOnHugeQuantities() {
        cart.addProduct(laptop, 1);

        assertInsufficientStock(() -> cartService.addItems(cartId,
                List.of(item(laptop, Integer.MAX_VALUE), item(laptop, Integer.MAX_VALUE))));
    }

    @Test
    void appliesNothingWhenOneBulkItemIsUnavailable() {
        cart.addProduct(laptop, 1);

        assertInsufficientStock(() -> cartService.addItems(cartId, List.of(item(laptop, 1), item(mouse, 51))));
        assertThat(cart.getItems()).hasSize(1);
        assertThat(quantityOf(laptop)).isEqualTo(1);
    }

    @Test
    void replacesQuantityOnUpdate() {
        cart.addProduct(laptop, 7);

        CartResponse response = cartService.updateQuantity(cartId, laptop.getId(), 10);

        assertThat(response.items()).singleElement().extracting(CartItemResponse::quantity).isEqualTo(10);
    }

    @Test
    void refusesUpdateAboveStock() {
        cart.addProduct(laptop, 7);

        assertInsufficientStock(() -> cartService.updateQuantity(cartId, laptop.getId(), 11));
        assertThat(quantityOf(laptop)).isEqualTo(7);
    }

    @Test
    void failsToUpdateOrRemoveProductThatIsNotInCart() {
        assertThatThrownBy(() -> cartService.updateQuantity(cartId, laptop.getId(), 1))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> cartService.removeItem(cartId, laptop.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void removesOnlyRequestedProduct() {
        cart.addProduct(laptop, 1);
        cart.addProduct(mouse, 1);

        cartService.removeItem(cartId, laptop.getId());

        assertThat(cart.getItems()).extracting(CartItem::getProduct).containsExactly(mouse);
    }

    @Test
    void deletesCart() {
        cartService.delete(cartId);

        verify(cartRepository).delete(cart);
    }

    private static CartItemRequest item(Product product, int quantity) {
        return new CartItemRequest(product.getId(), quantity);
    }

    private int quantityOf(Product product) {
        return cart.findItem(product.getId()).orElseThrow().getQuantity();
    }

    private static void assertInsufficientStock(ThrowingCallable action) {
        assertThatThrownBy(action)
                .asInstanceOf(type(ConflictException.class))
                .extracting(ConflictException::getCode).isEqualTo(ErrorCode.INSUFFICIENT_STOCK);
    }
}
