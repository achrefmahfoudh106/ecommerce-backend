package com.ecommerce.backend.controller;

import com.ecommerce.backend.dto.CategoryHierarchyResponse;
import com.ecommerce.backend.dto.CategoryRequest;
import com.ecommerce.backend.dto.CategoryResponse;
import com.ecommerce.backend.dto.PageQuery;
import com.ecommerce.backend.dto.PageResponse;
import com.ecommerce.backend.dto.ProductResponse;
import com.ecommerce.backend.service.CategoryService;
import com.ecommerce.backend.service.ProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/categories")
@Tag(name = "Categories")
public class CategoryController {

    private final CategoryService categoryService;
    private final ProductService productService;

    public CategoryController(CategoryService categoryService, ProductService productService) {
        this.categoryService = categoryService;
        this.productService = productService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a category, optionally under a parent")
    @ApiResponse(responseCode = "404", description = "The parent category does not exist")
    public ResponseEntity<CategoryResponse> create(@Valid @RequestBody CategoryRequest request) {
        CategoryResponse category = categoryService.create(request);
        return ResponseEntity.created(Locations.ofCreated(category.id())).body(category);
    }

    @GetMapping
    @Operation(summary = "List all categories")
    public PageResponse<CategoryResponse> list(@Valid @ParameterObject PageQuery query) {
        return categoryService.list(query);
    }

    @GetMapping("/hierarchy")
    @Operation(summary = "Get the whole category hierarchy as nested trees")
    public List<CategoryHierarchyResponse> getFullHierarchy() {
        return categoryService.getFullHierarchy();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a category")
    public CategoryResponse get(@PathVariable UUID id) {
        return categoryService.get(id);
    }

    @GetMapping("/{id}/hierarchy")
    @Operation(summary = "Get a category and its descendants as a nested tree")
    public CategoryHierarchyResponse getHierarchy(@PathVariable UUID id) {
        return categoryService.getHierarchy(id);
    }

    @GetMapping("/{id}/children")
    @Operation(summary = "List the direct subcategories of a category")
    public PageResponse<CategoryResponse> listChildren(
            @PathVariable UUID id, @Valid @ParameterObject PageQuery query) {
        return categoryService.listChildren(id, query);
    }

    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.OK)
    @Operation(summary = "Replace a category",
            description = "Omitting parentId moves the category to the top level.")
    @ApiResponse(responseCode = "409",
            description = "CATEGORY_CYCLE: the new parent is the category itself or one of its descendants")
    public CategoryResponse update(@PathVariable UUID id, @Valid @RequestBody CategoryRequest request) {
        return categoryService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a category without subcategories or products")
    @ApiResponse(responseCode = "409",
            description = "CATEGORY_NOT_EMPTY: the category still has subcategories or products")
    public void delete(@PathVariable UUID id) {
        categoryService.delete(id);
    }

    @GetMapping("/{id}/products")
    @Operation(summary = "List the products directly associated with a category")
    public PageResponse<ProductResponse> listProducts(
            @PathVariable UUID id, @Valid @ParameterObject PageQuery query) {
        return productService.listByCategory(id, query);
    }

    @PutMapping("/{categoryId}/products/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Associate a product with a category")
    @ApiResponse(responseCode = "409",
            description = "DUPLICATE_ASSOCIATION: the product already belongs to the category")
    public void addProduct(@PathVariable UUID categoryId, @PathVariable UUID productId) {
        productService.addToCategory(categoryId, productId);
    }

    @DeleteMapping("/{categoryId}/products/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove a product from a category")
    public void removeProduct(@PathVariable UUID categoryId, @PathVariable UUID productId) {
        productService.removeFromCategory(categoryId, productId);
    }
}
