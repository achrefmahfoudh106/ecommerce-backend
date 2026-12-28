package com.ecommerce.backend.mapper;

import com.ecommerce.backend.dto.CategorySummary;
import com.ecommerce.backend.dto.ProductResponse;
import com.ecommerce.backend.entity.Product;
import java.util.Comparator;
import java.util.List;

public final class ProductMapper {

    private ProductMapper() {
    }

    public static ProductResponse toResponse(Product product) {
        List<CategorySummary> categories = product.getCategories().stream()
                .map(category -> new CategorySummary(category.getId(), category.getName()))
                .sorted(Comparator.comparing(CategorySummary::name).thenComparing(CategorySummary::id))
                .toList();
        return new ProductResponse(
                product.getId(), product.getName(), product.getPrice(), product.getStockQuantity(), categories);
    }
}
