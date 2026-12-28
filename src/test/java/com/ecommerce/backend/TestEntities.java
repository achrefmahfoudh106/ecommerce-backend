package com.ecommerce.backend;

import com.ecommerce.backend.entity.Cart;
import com.ecommerce.backend.entity.Category;
import com.ecommerce.backend.entity.Product;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.test.util.ReflectionTestUtils;

/** Entities as they would be returned by a repository, with their identifier assigned. */
public final class TestEntities {

    private TestEntities() {
    }

    public static Category category(String name, Category parent) {
        return withId(new Category(name, null, parent));
    }

    public static Product product(String name, String price, int stock) {
        return withId(new Product(name, new BigDecimal(price), stock));
    }

    public static Cart cart() {
        return withId(new Cart());
    }

    public static <T> T withId(T entity) {
        ReflectionTestUtils.setField(entity, "id", UUID.randomUUID());
        return entity;
    }
}
