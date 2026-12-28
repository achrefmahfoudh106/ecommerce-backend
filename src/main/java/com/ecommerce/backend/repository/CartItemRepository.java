package com.ecommerce.backend.repository;

import com.ecommerce.backend.entity.CartItem;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CartItemRepository extends JpaRepository<CartItem, UUID> {

    boolean existsByProductId(UUID productId);
}
