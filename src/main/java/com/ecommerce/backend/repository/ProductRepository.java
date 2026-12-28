package com.ecommerce.backend.repository;

import com.ecommerce.backend.entity.Product;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ProductRepository extends JpaRepository<Product, UUID> {

    Page<Product> findByCategoriesId(UUID categoryId, Pageable pageable);

    boolean existsByCategoriesId(UUID categoryId);

    /**
     * Serializes the category changes of a product. Hibernate removes the last known category with
     * "DELETE ... WHERE product_id = ?", which would also remove one added in the meantime.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p WHERE p.id = :id")
    Optional<Product> findByIdForCategoryChange(UUID id);

    /**
     * A shared lock is enough because carts read the stock without changing it: price, stock and
     * existence are frozen until commit while other carts can still read the same product.
     * Rows are locked in id order so that overlapping bulk requests cannot deadlock.
     */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT p FROM Product p WHERE p.id IN :ids ORDER BY p.id")
    List<Product> findAllByIdWithStockLock(Collection<UUID> ids);
}
