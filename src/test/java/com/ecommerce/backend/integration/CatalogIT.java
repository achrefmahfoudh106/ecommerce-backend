package com.ecommerce.backend.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ecommerce.backend.dto.CategoryHierarchyResponse;
import com.ecommerce.backend.dto.CategoryRequest;
import com.ecommerce.backend.dto.CategoryResponse;
import com.ecommerce.backend.dto.CategorySummary;
import com.ecommerce.backend.dto.PageQuery;
import com.ecommerce.backend.dto.PageResponse;
import com.ecommerce.backend.dto.ProductRequest;
import com.ecommerce.backend.dto.ProductResponse;
import com.ecommerce.backend.entity.Category;
import com.ecommerce.backend.entity.Product;
import com.ecommerce.backend.exception.ConflictException;
import com.ecommerce.backend.repository.CategoryRepository;
import com.ecommerce.backend.repository.ProductRepository;
import com.ecommerce.backend.service.CategoryService;
import com.ecommerce.backend.service.ProductService;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class CatalogIT {

    private static final PageQuery FIRST_PAGE = new PageQuery(null, null);

    @Autowired
    private CategoryService categoryService;

    @Autowired
    private ProductService productService;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Test
    void persistsHierarchyAndReturnsOnlyRequestedSubtree() {
        UUID books = createCategory("Books", null);
        UUID novels = createCategory("Novels", books);
        createCategory("Crime", novels);
        createCategory("Comics", books);
        createCategory("Games", null);

        CategoryHierarchyResponse tree = categoryService.getHierarchy(books);

        assertThat(tree.children()).extracting(CategoryHierarchyResponse::name).containsExactly("Comics", "Novels");
        assertThat(tree.children().get(1).children())
                .extracting(CategoryHierarchyResponse::name).containsExactly("Crime");
        assertThat(categoryService.getFullHierarchy())
                .extracting(CategoryHierarchyResponse::name).containsExactly("Books", "Games");
        assertThat(categoryService.listChildren(books, FIRST_PAGE).content())
                .extracting(CategoryResponse::name).containsExactly("Comics", "Novels");
        List<String> childrenOfEntity = transaction.execute(status -> categoryRepository.findById(books)
                .orElseThrow().getChildren().stream().map(Category::getName).toList());
        assertThat(childrenOfEntity).containsExactlyInAnyOrder("Comics", "Novels");
    }

    @Test
    void refusesToMoveCategoryUnderItselfOrAnyDescendant() {
        UUID root = createCategory("Root", null);
        UUID child = createCategory("Child", root);
        UUID grandchild = createCategory("Grandchild", child);

        for (UUID invalidParent : List.of(root, child, grandchild)) {
            assertThatThrownBy(() -> moveCategory(root, "Root", invalidParent)).isInstanceOf(ConflictException.class);
        }
        assertThat(categoryService.get(root).parentId()).isNull();
    }

    @Test
    void movesCategoryWithItsDescendants() {
        UUID media = createCategory("Media", null);
        UUID books = createCategory("Books", media);
        createCategory("Novels", books);
        UUID culture = createCategory("Culture", null);

        moveCategory(books, "Books", culture);

        assertThat(categoryService.getHierarchy(media).children()).isEmpty();
        CategoryHierarchyResponse movedBooks = categoryService.getHierarchy(culture).children().getFirst();
        assertThat(movedBooks.children()).extracting(CategoryHierarchyResponse::name).containsExactly("Novels");
    }

    @Test
    void supportsNestingFarDeeperThanOneHierarchyResponse() {
        jdbc.update("""
                INSERT INTO categories (id, name, parent_id)
                SELECT md5('level' || n)::uuid, 'Level ' || n,
                       CASE WHEN n > 0 THEN md5('level' || (n - 1))::uuid END
                FROM generate_series(0, 2000) n""");
        UUID top = categoryIdByName("Level 0");
        UUID bottom = categoryIdByName("Level 2000");

        CategoryHierarchyResponse node = categoryService.getHierarchy(top);
        while (!node.children().isEmpty()) {
            node = node.children().getFirst();
        }

        assertThat(node.name()).isEqualTo("Level 100");
        assertThat(node.truncated()).isTrue();
        assertThat(categoryService.getHierarchy(node.id()).children())
                .extracting(CategoryHierarchyResponse::name).containsExactly("Level 101");
        assertThatThrownBy(() -> moveCategory(top, "Level 0", bottom)).isInstanceOf(ConflictException.class);
    }

    @Test
    void loadsHierarchyAndProductPageWithConstantNumberOfQueries() {
        UUID root = createCategory("Root", null);
        for (int i = 0; i < 10; i++) {
            UUID category = createCategory("Category " + i, root);
            createCategory("Child of " + i, category);
            productService.addToCategory(category, createProduct("Product " + i));
        }

        assertThat(countQueries(() -> categoryService.getHierarchy(root))).isEqualTo(2);
        assertThat(countQueries(() -> categoryService.getFullHierarchy())).isEqualTo(1);
        assertThat(countQueries(() -> productService.list(FIRST_PAGE))).isLessThanOrEqualTo(3);
        assertThat(countQueries(() -> categoryService.list(FIRST_PAGE))).isLessThanOrEqualTo(2);
    }

    @Test
    void persistsManyToManyAssociationFromBothSides() {
        UUID computers = createCategory("Computers", null);
        UUID work = createCategory("Work", null);
        UUID laptop = createProduct("Laptop");
        UUID desk = createProduct("Desk");

        productService.addToCategory(computers, laptop);
        productService.addToCategory(work, laptop);
        productService.addToCategory(work, desk);

        assertThat(productService.get(laptop).categories())
                .extracting(CategorySummary::name).containsExactly("Computers", "Work");
        assertThat(productService.listByCategory(work, FIRST_PAGE).content())
                .extracting(ProductResponse::name).containsExactly("Desk", "Laptop");
        List<String> productsFromCategory = transaction.execute(status -> categoryRepository.findById(work)
                .orElseThrow().getProducts().stream().map(Product::getName).toList());
        assertThat(productsFromCategory).containsExactlyInAnyOrder("Laptop", "Desk");
    }

    @Test
    void deletingProductRemovesItsAssociationsButNotItsCategories() {
        UUID computers = createCategory("Computers", null);
        UUID laptop = createProduct("Laptop");
        productService.addToCategory(computers, laptop);

        productService.delete(laptop);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM product_categories", Integer.class)).isZero();
        assertThat(categoryService.get(computers).name()).isEqualTo("Computers");
    }

    @Test
    void deletesCategoryOnlyOnceItIsEmpty() {
        UUID books = createCategory("Books", null);
        UUID novels = createCategory("Novels", books);
        UUID product = createProduct("Dune");
        productService.addToCategory(novels, product);

        assertThatThrownBy(() -> categoryService.delete(books)).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> categoryService.delete(novels)).isInstanceOf(ConflictException.class);

        productService.removeFromCategory(novels, product);
        categoryService.delete(novels);
        categoryService.delete(books);

        assertThat(categoryRepository.count()).isZero();
        assertThat(productService.get(product).name()).isEqualTo("Dune");
    }

    @Test
    void lazyProductReferenceCanBeUpdated() {
        UUID laptop = createProduct("Laptop");

        transaction.executeWithoutResult(status ->
                productRepository.getReferenceById(laptop).update("Laptop Pro", new BigDecimal("20.00"), 1));

        assertThat(productService.get(laptop).name()).isEqualTo("Laptop Pro");
    }

    @Test
    void renamingCategoryDoesNotLoadItsSiblings() {
        UUID root = createCategory("Root", null);
        UUID books = createCategory("Books", root);

        // Lock hierarchy, load category, load parent, check cycle, update.
        assertThat(countQueries(() -> moveCategory(books, "Printed books", root))).isEqualTo(5);
    }

    @Test
    void movingCategoryDoesNotLoadItsSiblings() {
        UUID oldParent = createCategory("Old parent", null);
        UUID newParent = createCategory("New parent", null);
        UUID moved = createCategory("Moved", oldParent);
        createCategory("Sibling", oldParent);

        // Lock hierarchy, load category, load new parent, check cycle, update.
        assertThat(countQueries(() -> moveCategory(moved, "Moved", newParent))).isEqualTo(5);
    }

    @Test
    void pagesAreStableWhenNamesAreIdentical() {
        for (int i = 0; i < 5; i++) {
            createProduct("Same name");
        }

        PageResponse<ProductResponse> first = productService.list(new PageQuery(0, 3));
        PageResponse<ProductResponse> second = productService.list(new PageQuery(1, 3));

        assertThat(first.totalElements()).isEqualTo(5);
        assertThat(first.totalPages()).isEqualTo(2);
        assertThat(first.content()).hasSize(3).doesNotContainAnyElementsOf(second.content());
        assertThat(second.content()).hasSize(2);
    }

    private long countQueries(Runnable action) {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        action.run();
        return statistics.getPrepareStatementCount();
    }

    private UUID createCategory(String name, UUID parentId) {
        return categoryService.create(new CategoryRequest(name, null, parentId)).id();
    }

    private void moveCategory(UUID id, String name, UUID parentId) {
        categoryService.update(id, new CategoryRequest(name, null, parentId));
    }

    private UUID createProduct(String name) {
        return productService.create(new ProductRequest(name, new BigDecimal("10.00"), 5)).id();
    }

    private UUID categoryIdByName(String name) {
        return jdbc.queryForObject("SELECT id FROM categories WHERE name = ?", UUID.class, name);
    }
}
