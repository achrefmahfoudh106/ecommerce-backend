package com.ecommerce.backend.entity;

import com.ecommerce.backend.exception.ErrorCode;
import com.ecommerce.backend.exception.InvalidRequestException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "products")
public class Product {

    private static final int PRICE_SCALE = 2;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, precision = 12, scale = PRICE_SCALE)
    private BigDecimal price;

    @Column(nullable = false)
    private Integer stockQuantity;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "product_categories",
            joinColumns = @JoinColumn(name = "product_id"),
            inverseJoinColumns = @JoinColumn(name = "category_id"))
    private Set<Category> categories = new HashSet<>();

    protected Product() {
    }

    public Product(String name, BigDecimal price, Integer stockQuantity) {
        update(name, price, stockQuantity);
    }

    public void update(String name, BigDecimal price, Integer stockQuantity) {
        if (price.signum() <= 0) {
            throw new InvalidRequestException(ErrorCode.INVALID_PRODUCT, "Price must be strictly positive");
        }
        if (price.scale() > PRICE_SCALE) {
            throw new InvalidRequestException(ErrorCode.INVALID_PRODUCT,
                    "Price must have at most %d decimal places".formatted(PRICE_SCALE));
        }
        if (stockQuantity < 0) {
            throw new InvalidRequestException(ErrorCode.INVALID_PRODUCT, "Stock quantity must not be negative");
        }
        this.name = name;
        this.price = price.setScale(PRICE_SCALE);
        this.stockQuantity = stockQuantity;
    }

    /** Returns {@code false} when the product already belongs to the category. */
    public boolean addCategory(Category category) {
        return categories.add(category);
    }

    /** Returns {@code false} when the product does not belong to the category. */
    public boolean removeCategory(Category category) {
        return categories.remove(category);
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public Integer getStockQuantity() {
        return stockQuantity;
    }

    public Set<Category> getCategories() {
        return Collections.unmodifiableSet(categories);
    }
}
