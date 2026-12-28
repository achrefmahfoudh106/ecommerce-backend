package com.ecommerce.backend.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/** The database refuses inconsistent data even when the application checks are bypassed. */
@IntegrationTest
class SchemaIT {

    private static final String INSERT_ITEM =
            "INSERT INTO cart_items (id, cart_id, product_id, quantity, unit_price) VALUES (?, ?, ?, ?, ?)";

    private final UUID categoryId = UUID.randomUUID();
    private final UUID productId = UUID.randomUUID();
    private final UUID cartId = UUID.randomUUID();

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private Flyway flyway;

    @BeforeEach
    void insertValidRows() {
        jdbc.update("INSERT INTO categories (id, name) VALUES (?, 'Books')", categoryId);
        insertProduct(productId, 10, 5);
        jdbc.update("INSERT INTO carts (id, created_at, updated_at) VALUES (?, now(), now())", cartId);
        insertItem(1, 10);
    }

    @Test
    void migrationsAreAppliedAndValid() {
        assertThat(flyway.validateWithResult().validationSuccessful).isTrue();
        assertThat(flyway.info().pending()).isEmpty();
        assertThat(flyway.info().applied()).isNotEmpty();
    }

    @Test
    void rejectsSameProductTwiceInOneCart() {
        assertViolates("uk_cart_items_cart_product", () -> insertItem(1, 10));
    }

    @Test
    void rejectsInvalidCartItemValues() {
        jdbc.update("DELETE FROM cart_items");

        assertViolates("ck_cart_items_quantity_positive", () -> insertItem(0, 10));
        assertViolates("ck_cart_items_unit_price_positive", () -> insertItem(1, 0));
    }

    @Test
    void rejectsInvalidProductValues() {
        assertViolates("ck_products_price_positive", () -> insertProduct(UUID.randomUUID(), 0, 1));
        assertViolates("ck_products_stock_not_negative", () -> insertProduct(UUID.randomUUID(), 1, -1));
    }

    @Test
    void rejectsCategoryThatIsItsOwnParent() {
        assertViolates("ck_categories_not_own_parent",
                () -> jdbc.update("UPDATE categories SET parent_id = id WHERE id = ?", categoryId));
    }

    @Test
    void rejectsDeletingReferencedRows() {
        jdbc.update("INSERT INTO categories (id, name, parent_id) VALUES (?, 'Novels', ?)",
                UUID.randomUUID(), categoryId);

        assertViolates("fk_cart_items_product", () -> jdbc.update("DELETE FROM products WHERE id = ?", productId));
        assertViolates("fk_categories_parent", () -> jdbc.update("DELETE FROM categories WHERE id = ?", categoryId));
    }

    @Test
    void rejectsDuplicateAssociation() {
        String insert = "INSERT INTO product_categories (product_id, category_id) VALUES (?, ?)";
        jdbc.update(insert, productId, categoryId);

        assertViolates("pk_product_categories", () -> jdbc.update(insert, productId, categoryId));
    }

    private void insertProduct(UUID id, int price, int stock) {
        jdbc.update("INSERT INTO products (id, name, price, stock_quantity) VALUES (?, 'Dune', ?, ?)",
                id, price, stock);
    }

    private void insertItem(int quantity, int unitPrice) {
        jdbc.update(INSERT_ITEM, UUID.randomUUID(), cartId, productId, quantity, unitPrice);
    }

    private static void assertViolates(String constraint, Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(constraint);
    }
}
