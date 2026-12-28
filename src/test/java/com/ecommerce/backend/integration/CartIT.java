package com.ecommerce.backend.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ecommerce.backend.dto.CartItemRequest;
import com.ecommerce.backend.dto.CartItemResponse;
import com.ecommerce.backend.dto.CartResponse;
import com.ecommerce.backend.dto.ProductRequest;
import com.ecommerce.backend.exception.ConflictException;
import com.ecommerce.backend.exception.ResourceNotFoundException;
import com.ecommerce.backend.service.CartService;
import com.ecommerce.backend.service.ProductService;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

@IntegrationTest
class CartIT {

    @Autowired
    private CartService cartService;

    @Autowired
    private ProductService productService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Test
    void reloadedCartIsIdenticalToReturnedOne() {
        UUID cartId = cartService.create().id();

        CartResponse returned = cartService.addItems(cartId,
                List.of(line(createProduct("Laptop", "999.9", 5), 1), line(createProduct("Mouse", "20", 5), 3)));

        assertThat(cartService.get(cartId)).isEqualTo(returned);
        assertThat(returned.total()).isEqualTo(new BigDecimal("1059.90"));
        assertThat(returned.updatedAt()).isAfter(returned.createdAt());
    }

    @Test
    void emptyCartHasZeroTotalAfterReload() {
        CartResponse created = cartService.create();

        assertThat(cartService.get(created.id())).isEqualTo(created);
        assertThat(created.total()).isEqualByComparingTo("0");
    }

    @Test
    void keepsPriceSnapshotAfterMerchantChangesPrice() {
        UUID cartId = cartService.create().id();
        UUID productId = createProduct("Laptop", "100.00", 5);
        cartService.addItem(cartId, line(productId, 1));

        productService.update(productId, new ProductRequest("Laptop", new BigDecimal("150.00"), 5));
        cartService.addItem(cartId, line(productId, 1));

        CartItemResponse item = cartService.get(cartId).items().getFirst();
        assertThat(item.unitPrice()).isEqualByComparingTo("100.00");
        assertThat(item.currentPrice()).isEqualByComparingTo("150.00");
        assertThat(item.subtotal()).isEqualByComparingTo("200.00");
    }

    @Test
    void failedBulkRequestLeavesCartUnchanged() {
        UUID cartId = cartService.create().id();
        UUID available = createProduct("Available", "10.00", 5);
        UUID scarce = createProduct("Scarce", "10.00", 1);
        CartResponse before = cartService.addItem(cartId, line(available, 1));

        assertThatThrownBy(() -> cartService.addItems(cartId, List.of(line(available, 1), line(scarce, 2))))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> cartService.addItems(cartId, List.of(line(available, 1), line(UUID.randomUUID(), 1))))
                .isInstanceOf(ResourceNotFoundException.class);

        assertThat(cartService.get(cartId)).isEqualTo(before);
    }

    @Test
    void removedItemIsDeletedAndCanBeAddedAgain() {
        UUID cartId = cartService.create().id();
        UUID productId = createProduct("Laptop", "10.00", 5);
        cartService.addItem(cartId, line(productId, 3));

        cartService.removeItem(cartId, productId);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM cart_items", Integer.class)).isZero();
        assertThat(cartService.addItem(cartId, line(productId, 1)).items()).hasSize(1);
    }

    @Test
    void productInCartCannotBeDeletedUntilItIsRemoved() {
        UUID cartId = cartService.create().id();
        UUID productId = createProduct("Laptop", "10.00", 5);
        cartService.addItem(cartId, line(productId, 1));

        assertThatThrownBy(() -> productService.delete(productId)).isInstanceOf(ConflictException.class);
        assertThat(cartService.get(cartId).items()).hasSize(1);

        cartService.removeItem(cartId, productId);
        productService.delete(productId);
        assertThatThrownBy(() -> productService.get(productId)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void deletingCartReleasesItsProductsAndKeepsOtherCarts() {
        UUID abandonedCart = cartService.create().id();
        UUID activeCart = cartService.create().id();
        UUID laptop = createProduct("Laptop", "10.00", 5);
        UUID mouse = createProduct("Mouse", "10.00", 5);
        cartService.addItems(abandonedCart, List.of(line(laptop, 1), line(mouse, 1)));
        cartService.addItem(activeCart, line(mouse, 1));

        cartService.delete(abandonedCart);

        assertThatThrownBy(() -> cartService.get(abandonedCart)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(cartService.get(activeCart).items()).hasSize(1);
        assertThatCode(() -> productService.delete(laptop)).doesNotThrowAnyException();
        assertThatThrownBy(() -> productService.delete(mouse)).isInstanceOf(ConflictException.class);
    }

    @Test
    void cartQueriesDoNotGrowWithNumberOfItems() {
        UUID cartId = cartService.create().id();
        List<CartItemRequest> lines = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            lines.add(line(createProduct("Product " + i, "1.00", 10), 1));
        }
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

        statistics.clear();
        cartService.addItems(cartId, lines);
        // Lock cart, lock products, load items, insert all items in one batch, update cart.
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(5);

        statistics.clear();
        cartService.get(cartId);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);

        statistics.clear();
        cartService.addItem(cartId, lines.getFirst());
        // Lock cart, load items, lock product, load other products, update item, update cart.
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(6);
    }

    private static CartItemRequest line(UUID productId, int quantity) {
        return new CartItemRequest(productId, quantity);
    }

    private UUID createProduct(String name, String price, int stock) {
        return productService.create(new ProductRequest(name, new BigDecimal(price), stock)).id();
    }
}
