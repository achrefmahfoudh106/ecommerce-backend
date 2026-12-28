package com.ecommerce.backend.service;

import static com.ecommerce.backend.TestEntities.category;
import static com.ecommerce.backend.TestEntities.product;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.type;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ecommerce.backend.TestEntities;
import com.ecommerce.backend.dto.CategorySummary;
import com.ecommerce.backend.dto.PageQuery;
import com.ecommerce.backend.dto.ProductRequest;
import com.ecommerce.backend.dto.ProductResponse;
import com.ecommerce.backend.entity.Category;
import com.ecommerce.backend.entity.Product;
import com.ecommerce.backend.exception.ConflictException;
import com.ecommerce.backend.exception.ErrorCode;
import com.ecommerce.backend.exception.InvalidRequestException;
import com.ecommerce.backend.exception.ResourceNotFoundException;
import com.ecommerce.backend.repository.CartItemRepository;
import com.ecommerce.backend.repository.CategoryRepository;
import com.ecommerce.backend.repository.ProductRepository;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private CartItemRepository cartItemRepository;

    @InjectMocks
    private ProductService productService;

    @Test
    void createsProductWithNormalizedPriceAndZeroStock() {
        when(productRepository.save(any())).thenAnswer(call -> TestEntities.withId(call.getArgument(0)));

        ProductResponse response = productService.create(request(" Laptop ", "999.9", 0));

        assertThat(response.id()).isNotNull();
        assertThat(response.name()).isEqualTo("Laptop");
        assertThat(response.price()).isEqualTo(new BigDecimal("999.90"));
        assertThat(response.stockQuantity()).isZero();
        assertThat(response.categories()).isEmpty();
    }

    @ParameterizedTest(name = "price {0}, stock {1}")
    @CsvSource({
        "0, 1, strictly positive",
        "-0.01, 1, strictly positive",
        "10.001, 1, decimal places",
        "10.00, -1, must not be negative"
    })
    void refusesToCreateInvalidProduct(String price, int stock, String expectedMessage) {
        assertThatThrownBy(() -> productService.create(request("Laptop", price, stock)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining(expectedMessage);
        verify(productRepository, never()).save(any());
    }

    @Test
    void acceptsSmallestPrice() {
        when(productRepository.save(any())).thenAnswer(call -> TestEntities.withId(call.getArgument(0)));

        assertThat(productService.create(request("Sticker", "0.01", 1)).price()).isEqualByComparingTo("0.01");
    }

    @Test
    void returnsProductWithItsCategoriesSortedByName() {
        Product product = existing(product("Laptop", "10.00", 5));
        Category work = category("Work", null);
        Category computers = category("Computers", null);
        product.addCategory(work);
        product.addCategory(computers);

        ProductResponse response = productService.get(product.getId());

        assertThat(response.categories()).containsExactly(
                new CategorySummary(computers.getId(), "Computers"), new CategorySummary(work.getId(), "Work"));
    }

    @Test
    void failsToReturnMissingProduct() {
        assertThatThrownBy(() -> productService.get(UUID.randomUUID()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updatesProductAndKeepsItsCategories() {
        Product product = existing(product("Laptop", "10.00", 5));
        product.addCategory(category("Computers", null));

        ProductResponse response = productService.update(product.getId(), request("Laptop Pro", "20.50", 8));

        assertThat(response.name()).isEqualTo("Laptop Pro");
        assertThat(response.price()).isEqualByComparingTo("20.50");
        assertThat(response.stockQuantity()).isEqualTo(8);
        assertThat(response.categories()).hasSize(1);
    }

    @Test
    void invalidUpdateLeavesProductUntouched() {
        Product product = existing(product("Laptop", "10.00", 5));

        assertThatThrownBy(() -> productService.update(product.getId(), request("Renamed", "20.00", -1)))
                .isInstanceOf(InvalidRequestException.class);
        assertThat(product.getName()).isEqualTo("Laptop");
        assertThat(product.getPrice()).isEqualByComparingTo("10.00");
    }

    @Test
    void failsToUpdateMissingProduct() {
        assertThatThrownBy(() -> productService.update(UUID.randomUUID(), request("Laptop", "10.00", 1)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void deletesProductThatIsInNoCart() {
        Product product = existing(product("Laptop", "10.00", 5));

        productService.delete(product.getId());

        verify(productRepository).delete(product);
    }

    @Test
    void refusesToDeleteProductReferencedByCart() {
        Product product = existing(product("Laptop", "10.00", 5));
        when(cartItemRepository.existsByProductId(product.getId())).thenReturn(true);

        assertThatThrownBy(() -> productService.delete(product.getId()))
                .asInstanceOf(type(ConflictException.class))
                .extracting(ConflictException::getCode).isEqualTo(ErrorCode.PRODUCT_IN_USE);
        verify(productRepository, never()).delete(any());
    }

    @Test
    void failsToDeleteMissingProduct() {
        assertThatThrownBy(() -> productService.delete(UUID.randomUUID()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void associatesProductWithSeveralCategories() {
        Product product = existingForCategoryChange(product("Laptop", "10.00", 5));
        Category computers = existing(category("Computers", null));
        Category work = existing(category("Work", null));

        productService.addToCategory(computers.getId(), product.getId());
        productService.addToCategory(work.getId(), product.getId());

        assertThat(product.getCategories()).containsExactlyInAnyOrder(computers, work);
    }

    @Test
    void refusesDuplicateAssociation() {
        Product product = existingForCategoryChange(product("Laptop", "10.00", 5));
        Category category = existing(category("Computers", null));
        product.addCategory(category);

        assertThatThrownBy(() -> productService.addToCategory(category.getId(), product.getId()))
                .asInstanceOf(type(ConflictException.class))
                .extracting(ConflictException::getCode).isEqualTo(ErrorCode.DUPLICATE_ASSOCIATION);
        assertThat(product.getCategories()).containsExactly(category);
    }

    @Test
    void failsToAssociateMissingProduct() {
        Category category = existing(category("Computers", null));

        assertThatThrownBy(() -> productService.addToCategory(category.getId(), UUID.randomUUID()))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageStartingWith("Product not found");
    }

    @Test
    void failsToAssociateProductWithMissingCategory() {
        assertThatThrownBy(() -> productService.addToCategory(UUID.randomUUID(), UUID.randomUUID()))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageStartingWith("Category not found");
    }

    @Test
    void removesProductFromOneCategoryOnly() {
        Product product = existingForCategoryChange(product("Laptop", "10.00", 5));
        Category computers = existing(category("Computers", null));
        Category work = category("Work", null);
        product.addCategory(computers);
        product.addCategory(work);

        productService.removeFromCategory(computers.getId(), product.getId());

        assertThat(product.getCategories()).containsExactly(work);
    }

    @Test
    void failsToRemoveProductFromCategoryItDoesNotBelongTo() {
        Product product = existingForCategoryChange(product("Laptop", "10.00", 5));
        Category category = existing(category("Computers", null));

        assertThatThrownBy(() -> productService.removeFromCategory(category.getId(), product.getId()))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("does not belong");
    }

    @Test
    void failsToListProductsOfMissingCategory() {
        assertThatThrownBy(() -> productService.listByCategory(UUID.randomUUID(), new PageQuery(null, null)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private static ProductRequest request(String name, String price, int stock) {
        return new ProductRequest(name, new BigDecimal(price), stock);
    }

    private Product existing(Product product) {
        when(productRepository.findById(product.getId())).thenReturn(Optional.of(product));
        return product;
    }

    private Product existingForCategoryChange(Product product) {
        when(productRepository.findByIdForCategoryChange(product.getId())).thenReturn(Optional.of(product));
        return product;
    }

    private Category existing(Category category) {
        when(categoryRepository.findById(category.getId())).thenReturn(Optional.of(category));
        return category;
    }
}
