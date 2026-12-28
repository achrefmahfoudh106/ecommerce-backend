package com.ecommerce.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "categories")
public class Category {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 1000)
    private String description;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id")
    private Category parent;

    /** Inverse side, read-only: a move only sets {@link #parent}, so that siblings are not loaded. */
    @OneToMany(mappedBy = "parent")
    private List<Category> children = new ArrayList<>();

    /** Inverse side, read-only: associations are changed through {@link Product}. */
    @ManyToMany(mappedBy = "categories")
    private List<Product> products = new ArrayList<>();

    protected Category() {
    }

    public Category(String name, String description, Category parent) {
        this.name = name;
        this.description = description;
        this.parent = parent;
    }

    public void rename(String name, String description) {
        this.name = name;
        this.description = description;
    }

    /** Callers must first check that {@code newParent} is not below this category. */
    public void moveTo(Category newParent) {
        parent = newParent;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public Category getParent() {
        return parent;
    }

    public List<Category> getChildren() {
        return Collections.unmodifiableList(children);
    }

    public List<Product> getProducts() {
        return Collections.unmodifiableList(products);
    }

    @Override
    public boolean equals(Object other) {
        return this == other
                || other instanceof Category category && id != null && id.equals(category.getId());
    }

    @Override
    public int hashCode() {
        return Category.class.hashCode();
    }
}
