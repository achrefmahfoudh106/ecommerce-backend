package com.ecommerce.backend.mapper;

import com.ecommerce.backend.dto.CategoryHierarchyResponse;
import com.ecommerce.backend.dto.CategoryResponse;
import com.ecommerce.backend.entity.Category;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

public final class CategoryMapper {

    private CategoryMapper() {
    }

    public static CategoryResponse toResponse(Category category) {
        return new CategoryResponse(
                category.getId(), category.getName(), category.getDescription(), parentIdOf(category));
    }

    /**
     * Assembles the trees below {@code roots} from already loaded categories, without touching the
     * lazy collections. Nodes deeper than {@code maxDepth} are left out and their parent is marked
     * as truncated.
     */
    public static List<CategoryHierarchyResponse> toHierarchy(
            List<Category> roots, List<Category> categories, int maxDepth) {
        Map<UUID, List<Category>> childrenByParentId = categories.stream()
                .filter(category -> category.getParent() != null)
                .collect(Collectors.groupingBy(CategoryMapper::parentIdOf));
        return toNodes(roots, childrenByParentId, maxDepth);
    }

    private static List<CategoryHierarchyResponse> toNodes(
            List<Category> categories, Map<UUID, List<Category>> childrenByParentId, int remainingDepth) {
        return categories.stream()
                .map(category -> toNode(category, childrenByParentId, remainingDepth))
                .toList();
    }

    private static CategoryHierarchyResponse toNode(
            Category category, Map<UUID, List<Category>> childrenByParentId, int remainingDepth) {
        List<Category> children = childrenByParentId.getOrDefault(category.getId(), List.of());
        boolean truncated = remainingDepth == 0 && !children.isEmpty();
        return new CategoryHierarchyResponse(
                category.getId(),
                category.getName(),
                category.getDescription(),
                truncated ? List.of() : toNodes(children, childrenByParentId, remainingDepth - 1),
                truncated);
    }

    private static UUID parentIdOf(Category category) {
        return category.getParent() == null ? null : category.getParent().getId();
    }
}
