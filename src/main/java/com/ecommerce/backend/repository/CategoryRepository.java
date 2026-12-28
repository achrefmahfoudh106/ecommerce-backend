package com.ecommerce.backend.repository;

import com.ecommerce.backend.entity.Category;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface CategoryRepository extends JpaRepository<Category, UUID> {

    Page<Category> findByParentId(UUID parentId, Pageable pageable);

    boolean existsByParentId(UUID parentId);

    /**
     * Serializes category moves until the end of the transaction. Without it, moving A under B and
     * B under A at the same time would pass both cycle checks and create a cycle.
     */
    @Query(value = "SELECT CAST(pg_advisory_xact_lock(hashtext('category-hierarchy')) AS text)", nativeQuery = true)
    String lockHierarchy();

    /** Tells whether {@code candidateId} is {@code categoryId} itself or one of its ancestors. */
    @Query(value = """
            WITH RECURSIVE ancestors AS (
                SELECT id, parent_id FROM categories WHERE id = :categoryId
                UNION
                SELECT c.id, c.parent_id FROM categories c JOIN ancestors a ON c.id = a.parent_id
            )
            SELECT EXISTS (SELECT 1 FROM ancestors WHERE id = :candidateId)
            """, nativeQuery = true)
    boolean isSelfOrAncestor(UUID candidateId, UUID categoryId);

    /** Loads a category and its descendants, down to {@code maxDepth} levels below it. */
    @Query(value = """
            WITH RECURSIVE subtree AS (
                SELECT id, 0 AS depth FROM categories WHERE id = :rootId
                UNION ALL
                SELECT c.id, s.depth + 1 FROM categories c JOIN subtree s ON c.parent_id = s.id
                WHERE s.depth < :maxDepth
            )
            SELECT c.* FROM categories c JOIN subtree s ON s.id = c.id ORDER BY c.name, c.id
            """, nativeQuery = true)
    List<Category> findSubtree(UUID rootId, int maxDepth);
}
