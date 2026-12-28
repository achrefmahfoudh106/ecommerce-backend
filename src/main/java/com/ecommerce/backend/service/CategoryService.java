package com.ecommerce.backend.service;

import com.ecommerce.backend.dto.CategoryHierarchyResponse;
import com.ecommerce.backend.dto.CategoryRequest;
import com.ecommerce.backend.dto.CategoryResponse;
import com.ecommerce.backend.dto.PageQuery;
import com.ecommerce.backend.dto.PageResponse;
import com.ecommerce.backend.entity.Category;
import com.ecommerce.backend.exception.ConflictException;
import com.ecommerce.backend.exception.ErrorCode;
import com.ecommerce.backend.exception.ResourceNotFoundException;
import com.ecommerce.backend.mapper.CategoryMapper;
import com.ecommerce.backend.repository.CategoryRepository;
import com.ecommerce.backend.repository.ProductRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CategoryService {

    /** Categories can be nested without limit, but JSON parsers reject very deep documents. */
    static final int MAX_HIERARCHY_DEPTH = 100;

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;

    public CategoryService(CategoryRepository categoryRepository, ProductRepository productRepository) {
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
    }

    @Transactional
    public CategoryResponse create(CategoryRequest request) {
        Category parent = request.parentId() == null ? null : findCategory(request.parentId());
        Category category = new Category(request.name().strip(), request.description(), parent);
        return CategoryMapper.toResponse(categoryRepository.save(category));
    }

    public CategoryResponse get(UUID id) {
        return CategoryMapper.toResponse(findCategory(id));
    }

    public PageResponse<CategoryResponse> list(PageQuery query) {
        return PageResponse.of(categoryRepository.findAll(query.toPageable()), CategoryMapper::toResponse);
    }

    public PageResponse<CategoryResponse> listChildren(UUID id, PageQuery query) {
        requireExists(id);
        return PageResponse.of(
                categoryRepository.findByParentId(id, query.toPageable()), CategoryMapper::toResponse);
    }

    public List<CategoryHierarchyResponse> getFullHierarchy() {
        List<Category> categories = categoryRepository.findAll(Sort.by("name", "id"));
        List<Category> roots = categories.stream().filter(category -> category.getParent() == null).toList();
        return CategoryMapper.toHierarchy(roots, categories, MAX_HIERARCHY_DEPTH);
    }

    public CategoryHierarchyResponse getHierarchy(UUID id) {
        Category root = findCategory(id);
        // One extra level tells whether the deepest returned categories have children of their own.
        List<Category> subtree = categoryRepository.findSubtree(id, MAX_HIERARCHY_DEPTH + 1);
        return CategoryMapper.toHierarchy(List.of(root), subtree, MAX_HIERARCHY_DEPTH).getFirst();
    }

    @Transactional
    public CategoryResponse update(UUID id, CategoryRequest request) {
        if (request.parentId() != null) {
            // Must come before any read, so that the cycle check sees moves committed while waiting.
            categoryRepository.lockHierarchy();
        }
        Category category = findCategory(id);
        Category newParent = request.parentId() == null ? null : findNewParent(id, request.parentId());
        category.rename(request.name().strip(), request.description());
        category.moveTo(newParent);
        return CategoryMapper.toResponse(category);
    }

    @Transactional
    public void delete(UUID id) {
        Category category = findCategory(id);
        if (categoryRepository.existsByParentId(id)) {
            throw new ConflictException(ErrorCode.CATEGORY_NOT_EMPTY, "Category still has subcategories: " + id);
        }
        if (productRepository.existsByCategoriesId(id)) {
            throw new ConflictException(ErrorCode.CATEGORY_NOT_EMPTY, "Category still has products: " + id);
        }
        categoryRepository.delete(category);
    }

    private Category findNewParent(UUID categoryId, UUID parentId) {
        Category parent = findCategory(parentId);
        if (categoryRepository.isSelfOrAncestor(categoryId, parentId)) {
            throw new ConflictException(ErrorCode.CATEGORY_CYCLE,
                    "Category %s cannot be moved under itself or one of its descendants".formatted(categoryId));
        }
        return parent;
    }

    private Category findCategory(UUID id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category", id));
    }

    private void requireExists(UUID id) {
        if (!categoryRepository.existsById(id)) {
            throw new ResourceNotFoundException("Category", id);
        }
    }
}
