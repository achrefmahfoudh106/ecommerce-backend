package com.ecommerce.backend.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ecommerce.backend.dto.CartItemRequest;
import com.ecommerce.backend.dto.CartItemResponse;
import com.ecommerce.backend.dto.CategoryRequest;
import com.ecommerce.backend.dto.CategorySummary;
import com.ecommerce.backend.dto.ProductRequest;
import com.ecommerce.backend.exception.ConflictException;
import com.ecommerce.backend.exception.ResourceNotFoundException;
import com.ecommerce.backend.service.CartService;
import com.ecommerce.backend.service.CategoryService;
import com.ecommerce.backend.service.ProductService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Most tests keep a first transaction open while a second request runs in another thread, which
 * makes the interleaving deterministic instead of relying on timing.
 */
@IntegrationTest
class ConcurrencyIT {

    private static final long BLOCKED_AFTER_MILLIS = 300;

    private final ExecutorService executor = Executors.newFixedThreadPool(8);

    @Autowired
    private CategoryService categoryService;

    @Autowired
    private ProductService productService;

    @Autowired
    private CartService cartService;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private JdbcTemplate jdbc;

    @AfterEach
    void stopExecutor() {
        executor.shutdownNow();
    }

    @Test
    void oppositeCategoryMovesCannotCreateCycle() {
        UUID a = createCategory("A");
        UUID b = createCategory("B");

        Future<?> secondMove = runBlockedBy(() -> moveUnder(a, "A", b), () -> moveUnder(b, "B", a));

        assertThatThrownBy(() -> await(secondMove)).isInstanceOf(ConflictException.class);
        assertThat(categoryService.get(a).parentId()).isEqualTo(b);
        assertThat(categoryService.get(b).parentId()).isNull();
    }

    @Test
    void concurrentAdditionsToSameCartCannotExceedStock() {
        UUID cartId = cartService.create().id();
        UUID productId = createProduct(10);

        Future<?> secondAddition = runBlockedBy(
                () -> addToCart(cartId, productId, 6), () -> addToCart(cartId, productId, 5));

        assertThatThrownBy(() -> await(secondAddition)).isInstanceOf(ConflictException.class);
        assertThat(quantitiesIn(cartId)).containsExactly(6);
    }

    @Test
    void parallelAdditionsToSameCartAreAllCountedInOneItem() throws Exception {
        UUID cartId = cartService.create().id();
        UUID productId = createProduct(100);

        List<Future<?>> additions = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            additions.add(executor.submit(() -> addToCart(cartId, productId, 1)));
        }
        for (Future<?> addition : additions) {
            await(addition);
        }

        assertThat(quantitiesIn(cartId)).containsExactly(20);
    }

    @Test
    void differentCartsCanReadSameProductAtTheSameTime() {
        UUID firstCart = cartService.create().id();
        UUID secondCart = cartService.create().id();
        UUID productId = createProduct(10);

        transaction.executeWithoutResult(status -> {
            addToCart(firstCart, productId, 10);
            Future<?> other = executor.submit(() -> addToCart(secondCart, productId, 10));
            assertThatCode(() -> await(other)).doesNotThrowAnyException();
        });

        assertThat(quantitiesIn(firstCart)).containsExactly(10);
        assertThat(quantitiesIn(secondCart)).containsExactly(10);
    }

    @Test
    void overlappingBulkAdditionsInOppositeOrderDoNotDeadlock() throws Exception {
        List<CartItemRequest> lines = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            lines.add(new CartItemRequest(createProduct(1000), 1));
        }
        List<CartItemRequest> reversed = new ArrayList<>(lines);
        Collections.reverse(reversed);

        List<Future<?>> additions = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            List<CartItemRequest> request = i % 2 == 0 ? lines : reversed;
            additions.add(executor.submit(() -> cartService.addItems(cartService.create().id(), request)));
        }

        for (Future<?> addition : additions) {
            await(addition);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM cart_items", Integer.class)).isEqualTo(16 * 30);
    }

    @Test
    void additionWaitsForStockUpdateAndUsesCommittedValues() throws Exception {
        UUID cartId = cartService.create().id();
        UUID productId = createProduct(1);

        Future<?> addition = runBlockedBy(
                () -> productService.update(productId, new ProductRequest("Product", new BigDecimal("12.00"), 5)),
                () -> addToCart(cartId, productId, 5));
        await(addition);

        CartItemResponse item = cartService.get(cartId).items().getFirst();
        assertThat(item.quantity()).isEqualTo(5);
        assertThat(item.unitPrice()).isEqualByComparingTo("12.00");
    }

    @Test
    void removingLastKnownCategoryKeepsAssociationAddedMeanwhile() throws Exception {
        UUID oldCategory = createCategory("Old");
        UUID newCategory = createCategory("New");
        UUID productId = createProduct(1);
        productService.addToCategory(oldCategory, productId);

        Future<?> removal = runBlockedBy(
                () -> productService.addToCategory(newCategory, productId),
                () -> productService.removeFromCategory(oldCategory, productId));
        await(removal);

        assertThat(productService.get(productId).categories())
                .extracting(CategorySummary::name).containsExactly("New");
    }

    @Test
    void productCannotDisappearWhileItIsAddedToCart() {
        UUID cartId = cartService.create().id();
        UUID productId = createProduct(5);

        Future<?> deletion = runBlockedBy(
                () -> addToCart(cartId, productId, 1), () -> productService.delete(productId));

        assertThatThrownBy(() -> await(deletion)).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(cartService.get(cartId).items()).hasSize(1);
    }

    @Test
    void additionFailsCleanlyWhenProductIsDeletedMeanwhile() {
        UUID cartId = cartService.create().id();
        UUID productId = createProduct(5);

        Future<?> addition = runBlockedBy(
                () -> jdbc.update("DELETE FROM products WHERE id = ?", productId),
                () -> addToCart(cartId, productId, 1));

        assertThatThrownBy(() -> await(addition)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void additionFailsCleanlyWhenCartIsDeletedMeanwhile() {
        UUID cartId = cartService.create().id();
        UUID productId = createProduct(5);

        Future<?> addition = runBlockedBy(
                () -> cartService.delete(cartId), () -> addToCart(cartId, productId, 1));

        assertThatThrownBy(() -> await(addition)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void waitingForLockIsBounded() {
        UUID cartId = cartService.create().id();
        UUID productId = createProduct(5);

        assertThat(jdbc.queryForObject("SHOW lock_timeout", String.class)).isEqualTo("5s");
        transaction.executeWithoutResult(status -> {
            addToCart(cartId, productId, 1);
            Future<?> blocked = executor.submit(() -> transaction.executeWithoutResult(other -> {
                jdbc.execute("SET LOCAL lock_timeout = '200ms'");
                addToCart(cartId, productId, 1);
            }));
            assertThatThrownBy(() -> await(blocked)).isInstanceOf(ConcurrencyFailureException.class);
        });
    }

    /** Starts {@code second} while the transaction of {@code first} is open, checks that it waits, then commits. */
    private Future<?> runBlockedBy(Runnable first, Runnable second) {
        return transaction.execute(status -> {
            first.run();
            status.flush();
            Future<?> future = executor.submit(second);
            assertThatThrownBy(() -> future.get(BLOCKED_AFTER_MILLIS, TimeUnit.MILLISECONDS))
                    .isInstanceOf(TimeoutException.class);
            return future;
        });
    }

    private static void await(Future<?> future) throws Exception {
        try {
            future.get(10, TimeUnit.SECONDS);
        } catch (ExecutionException ex) {
            throw (Exception) ex.getCause();
        }
    }

    private UUID createCategory(String name) {
        return categoryService.create(new CategoryRequest(name, null, null)).id();
    }

    private void moveUnder(UUID id, String name, UUID parentId) {
        categoryService.update(id, new CategoryRequest(name, null, parentId));
    }

    private UUID createProduct(int stock) {
        return productService.create(new ProductRequest("Product", new BigDecimal("10.00"), stock)).id();
    }

    private void addToCart(UUID cartId, UUID productId, int quantity) {
        cartService.addItem(cartId, new CartItemRequest(productId, quantity));
    }

    private List<Integer> quantitiesIn(UUID cartId) {
        return cartService.get(cartId).items().stream().map(CartItemResponse::quantity).toList();
    }
}
