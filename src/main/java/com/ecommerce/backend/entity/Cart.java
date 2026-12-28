package com.ecommerce.backend.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Entity
@Table(name = "carts")
public class Cart {

    private static final BigDecimal EMPTY_TOTAL = new BigDecimal("0.00");

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToMany(mappedBy = "cart", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<CartItem> items = new ArrayList<>();

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    public Cart() {
        createdAt = currentTime();
        updatedAt = createdAt;
    }

    /** An item already in the cart keeps the unit price captured when it was first added. */
    public void addProduct(Product product, int quantity) {
        findItem(product.getId()).ifPresentOrElse(
                item -> item.changeQuantity(Math.addExact(item.getQuantity(), quantity)),
                () -> items.add(new CartItem(this, product, quantity)));
        updatedAt = currentTime();
    }

    public void changeQuantity(CartItem item, int quantity) {
        item.changeQuantity(quantity);
        updatedAt = currentTime();
    }

    public void removeItem(CartItem item) {
        items.remove(item);
        updatedAt = currentTime();
    }

    public Optional<CartItem> findItem(UUID productId) {
        return items.stream()
                .filter(item -> item.getProduct().getId().equals(productId))
                .findFirst();
    }

    public BigDecimal calculateTotal() {
        return items.stream()
                .map(CartItem::calculateSubtotal)
                .reduce(EMPTY_TOTAL, BigDecimal::add);
    }

    /** PostgreSQL stores microseconds: truncating keeps responses identical before and after a reload. */
    private static Instant currentTime() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    public UUID getId() {
        return id;
    }

    public List<CartItem> getItems() {
        return Collections.unmodifiableList(items);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
