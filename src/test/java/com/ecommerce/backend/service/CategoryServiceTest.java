package com.ecommerce.backend.service;

import static com.ecommerce.backend.TestEntities.category;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.type;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ecommerce.backend.TestEntities;
import com.ecommerce.backend.dto.CategoryHierarchyResponse;
import com.ecommerce.backend.dto.CategoryRequest;
import com.ecommerce.backend.dto.CategoryResponse;
import com.ecommerce.backend.dto.PageQuery;
import com.ecommerce.backend.entity.Category;
import com.ecommerce.backend.exception.ConflictException;
import com.ecommerce.backend.exception.ErrorCode;
import com.ecommerce.backend.exception.ResourceNotFoundException;
import com.ecommerce.backend.repository.CategoryRepository;
import com.ecommerce.backend.repository.ProductRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;

@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private CategoryService categoryService;

    @Test
    void createsRootCategoryWithTrimmedName() {
        when(categoryRepository.save(any())).thenAnswer(call -> TestEntities.withId(call.getArgument(0)));

        CategoryResponse response = categoryService.create(new CategoryRequest("  Books ", "All books", null));

        assertThat(response.id()).isNotNull();
        assertThat(response.name()).isEqualTo("Books");
        assertThat(response.description()).isEqualTo("All books");
        assertThat(response.parentId()).isNull();
    }

    @Test
    void createsNestedCategoryUnderItsParent() {
        Category parent = existing(category("Books", null));
        when(categoryRepository.save(any())).thenAnswer(call -> TestEntities.withId(call.getArgument(0)));

        CategoryResponse response = categoryService.create(new CategoryRequest("Novels", null, parent.getId()));

        assertThat(response.parentId()).isEqualTo(parent.getId());
        assertThat(parent.getChildren()).extracting(Category::getName).containsExactly("Novels");
    }

    @Test
    void refusesToCreateCategoryUnderMissingParent() {
        CategoryRequest request = new CategoryRequest("Novels", null, UUID.randomUUID());

        assertThatThrownBy(() -> categoryService.create(request))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(request.parentId().toString());
        verify(categoryRepository, never()).save(any());
    }

    @Test
    void returnsExistingCategory() {
        Category category = existing(category("Books", null));

        assertThat(categoryService.get(category.getId()))
                .isEqualTo(new CategoryResponse(category.getId(), "Books", null, null));
    }

    @Test
    void failsToReturnMissingCategory() {
        assertThatThrownBy(() -> categoryService.get(UUID.randomUUID()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void failsToListChildrenOfMissingCategory() {
        assertThatThrownBy(() -> categoryService.listChildren(UUID.randomUUID(), new PageQuery(null, null)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void updatesNameAndDescriptionWithoutChangingParent() {
        Category parent = existing(category("Media", null));
        Category category = existing(category("Books", parent));

        CategoryResponse response = categoryService.update(
                category.getId(), new CategoryRequest("Printed books", "Paper only", parent.getId()));

        assertThat(response)
                .isEqualTo(new CategoryResponse(category.getId(), "Printed books", "Paper only", parent.getId()));
        assertThat(parent.getChildren()).containsExactly(category);
    }

    @Test
    void failsToUpdateMissingCategory() {
        assertThatThrownBy(() -> categoryService.update(UUID.randomUUID(), new CategoryRequest("X", null, null)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void movesCategoryToAnotherParentAndUpdatesBothSides() {
        Category oldParent = category("Media", null);
        Category newParent = existing(category("Culture", null));
        Category category = existing(category("Books", oldParent));

        CategoryResponse response = categoryService.update(
                category.getId(), new CategoryRequest("Books", null, newParent.getId()));

        assertThat(response.parentId()).isEqualTo(newParent.getId());
        assertThat(oldParent.getChildren()).isEmpty();
        assertThat(newParent.getChildren()).containsExactly(category);
    }

    @Test
    void movesCategoryToTopLevelWhenParentIsOmitted() {
        Category parent = category("Media", null);
        Category category = existing(category("Books", parent));

        CategoryResponse response = categoryService.update(
                category.getId(), new CategoryRequest("Books", null, null));

        assertThat(response.parentId()).isNull();
        assertThat(parent.getChildren()).isEmpty();
    }

    @Test
    void refusesMoveUnderMissingParent() {
        Category category = existing(category("Books", null));
        CategoryRequest request = new CategoryRequest("Books", null, UUID.randomUUID());

        assertThatThrownBy(() -> categoryService.update(category.getId(), request))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThat(category.getParent()).isNull();
    }

    @Test
    void refusesMoveThatWouldCreateCycleAndLeavesCategoryUntouched() {
        Category root = existing(category("Root", null));
        Category grandchild = existing(category("Grandchild", category("Child", root)));
        when(categoryRepository.isSelfOrAncestor(root.getId(), grandchild.getId())).thenReturn(true);

        assertThatThrownBy(() -> categoryService.update(
                root.getId(), new CategoryRequest("Renamed", null, grandchild.getId())))
                .asInstanceOf(type(ConflictException.class))
                .extracting(ConflictException::getCode).isEqualTo(ErrorCode.CATEGORY_CYCLE);
        assertThat(root.getParent()).isNull();
        assertThat(root.getName()).isEqualTo("Root");
    }

    @Test
    void locksHierarchyBeforeReadingAnythingDuringMove() {
        Category parent = existing(category("Media", null));
        Category category = existing(category("Books", null));

        categoryService.update(category.getId(), new CategoryRequest("Books", null, parent.getId()));

        InOrder order = inOrder(categoryRepository);
        order.verify(categoryRepository).lockHierarchy();
        order.verify(categoryRepository).findById(category.getId());
        order.verify(categoryRepository).isSelfOrAncestor(category.getId(), parent.getId());
    }

    @Test
    void deletesEmptyCategory() {
        Category category = existing(category("Books", null));

        categoryService.delete(category.getId());

        verify(categoryRepository).delete(category);
    }

    @Test
    void refusesToDeleteCategoryWithChildren() {
        Category category = existing(category("Books", null));
        when(categoryRepository.existsByParentId(category.getId())).thenReturn(true);

        assertDeletionRefused(category);
    }

    @Test
    void refusesToDeleteCategoryWithProducts() {
        Category category = existing(category("Books", null));
        when(productRepository.existsByCategoriesId(category.getId())).thenReturn(true);

        assertDeletionRefused(category);
    }

    @Test
    void failsToDeleteMissingCategory() {
        assertThatThrownBy(() -> categoryService.delete(UUID.randomUUID()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void buildsFullHierarchyAsNestedTrees() {
        Category books = category("Books", null);
        Category novels = category("Novels", books);
        Category crime = category("Crime", novels);
        Category games = category("Games", null);
        when(categoryRepository.findAll(any(Sort.class))).thenReturn(List.of(books, crime, games, novels));

        List<CategoryHierarchyResponse> hierarchy = categoryService.getFullHierarchy();

        assertThat(hierarchy).extracting(CategoryHierarchyResponse::name).containsExactly("Books", "Games");
        CategoryHierarchyResponse novelsNode = hierarchy.getFirst().children().getFirst();
        assertThat(novelsNode.name()).isEqualTo("Novels");
        assertThat(novelsNode.children()).extracting(CategoryHierarchyResponse::name).containsExactly("Crime");
        assertThat(hierarchy.get(1).children()).isEmpty();
    }

    @Test
    void marksDeepestReturnedCategoryAsTruncatedOnlyWhenItHasChildren() {
        List<Category> chain = chainOfLevels(CategoryService.MAX_HIERARCHY_DEPTH + 2);
        Category root = existing(chain.getFirst());
        Category secondLevel = existing(chain.get(1));
        when(categoryRepository.findSubtree(any(), anyInt())).thenReturn(chain);

        CategoryHierarchyResponse fromRoot = deepest(categoryService.getHierarchy(root.getId()));
        CategoryHierarchyResponse fromSecondLevel = deepest(categoryService.getHierarchy(secondLevel.getId()));

        assertThat(fromRoot.id()).isEqualTo(chain.get(CategoryService.MAX_HIERARCHY_DEPTH).getId());
        assertThat(fromRoot.truncated()).isTrue();
        assertThat(fromSecondLevel.id()).isEqualTo(chain.getLast().getId());
        assertThat(fromSecondLevel.truncated()).isFalse();
    }

    private void assertDeletionRefused(Category category) {
        assertThatThrownBy(() -> categoryService.delete(category.getId()))
                .asInstanceOf(type(ConflictException.class))
                .extracting(ConflictException::getCode).isEqualTo(ErrorCode.CATEGORY_NOT_EMPTY);
        verify(categoryRepository, never()).delete(any());
    }

    private static List<Category> chainOfLevels(int levels) {
        List<Category> chain = new ArrayList<>();
        Category parent = null;
        for (int level = 0; level < levels; level++) {
            parent = category("Level " + level, parent);
            chain.add(parent);
        }
        return chain;
    }

    private static CategoryHierarchyResponse deepest(CategoryHierarchyResponse node) {
        while (!node.children().isEmpty()) {
            node = node.children().getFirst();
        }
        return node;
    }

    private Category existing(Category category) {
        when(categoryRepository.findById(category.getId())).thenReturn(Optional.of(category));
        return category;
    }
}
