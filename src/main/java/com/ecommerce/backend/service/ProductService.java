package com.ecommerce.backend.service;

import com.ecommerce.backend.dto.PageQuery;
import com.ecommerce.backend.dto.PageResponse;
import com.ecommerce.backend.dto.ProductRequest;
import com.ecommerce.backend.dto.ProductResponse;
import com.ecommerce.backend.entity.Category;
import com.ecommerce.backend.entity.Product;
import com.ecommerce.backend.exception.ConflictException;
import com.ecommerce.backend.exception.ErrorCode;
import com.ecommerce.backend.exception.ResourceNotFoundException;
import com.ecommerce.backend.mapper.ProductMapper;
import com.ecommerce.backend.repository.CartItemRepository;
import com.ecommerce.backend.repository.CategoryRepository;
import com.ecommerce.backend.repository.ProductRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ProductService {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final CartItemRepository cartItemRepository;

    public ProductService(ProductRepository productRepository, CategoryRepository categoryRepository,
            CartItemRepository cartItemRepository) {
        this.productRepository = productRepository;
        this.categoryRepository = categoryRepository;
        this.cartItemRepository = cartItemRepository;
    }

    @Transactional
    public ProductResponse create(ProductRequest request) {
        Product product = new Product(request.name().strip(), request.price(), request.stockQuantity());
        return ProductMapper.toResponse(productRepository.save(product));
    }

    public ProductResponse get(UUID id) {
        return ProductMapper.toResponse(findProduct(id));
    }

    public PageResponse<ProductResponse> list(PageQuery query) {
        return PageResponse.of(productRepository.findAll(query.toPageable()), ProductMapper::toResponse);
    }

    public PageResponse<ProductResponse> listByCategory(UUID categoryId, PageQuery query) {
        if (!categoryRepository.existsById(categoryId)) {
            throw new ResourceNotFoundException("Category", categoryId);
        }
        return PageResponse.of(
                productRepository.findByCategoriesId(categoryId, query.toPageable()), ProductMapper::toResponse);
    }

    @Transactional
    public ProductResponse update(UUID id, ProductRequest request) {
        Product product = findProduct(id);
        product.update(request.name().strip(), request.price(), request.stockQuantity());
        return ProductMapper.toResponse(product);
    }

    @Transactional
    public void delete(UUID id) {
        Product product = findProduct(id);
        if (cartItemRepository.existsByProductId(id)) {
            throw new ConflictException(ErrorCode.PRODUCT_IN_USE, "Product is referenced by existing carts: " + id);
        }
        productRepository.delete(product);
    }

    @Transactional
    public void addToCategory(UUID categoryId, UUID productId) {
        Category category = findCategory(categoryId);
        Product product = findProductForCategoryChange(productId);
        if (!product.addCategory(category)) {
            throw new ConflictException(ErrorCode.DUPLICATE_ASSOCIATION,
                    "Product %s already belongs to category %s".formatted(productId, categoryId));
        }
    }

    @Transactional
    public void removeFromCategory(UUID categoryId, UUID productId) {
        Category category = findCategory(categoryId);
        Product product = findProductForCategoryChange(productId);
        if (!product.removeCategory(category)) {
            throw new ResourceNotFoundException(
                    "Product %s does not belong to category %s".formatted(productId, categoryId));
        }
    }

    private Product findProduct(UUID id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product", id));
    }

    private Product findProductForCategoryChange(UUID id) {
        return productRepository.findByIdForCategoryChange(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product", id));
    }

    private Category findCategory(UUID id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category", id));
    }
}
