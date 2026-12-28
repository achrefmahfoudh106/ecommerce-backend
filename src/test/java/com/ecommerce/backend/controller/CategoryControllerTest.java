package com.ecommerce.backend.controller;

import static org.hamcrest.Matchers.endsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ecommerce.backend.dto.CategoryHierarchyResponse;
import com.ecommerce.backend.dto.CategoryRequest;
import com.ecommerce.backend.dto.CategoryResponse;
import com.ecommerce.backend.dto.PageQuery;
import com.ecommerce.backend.dto.PageResponse;
import com.ecommerce.backend.exception.ConflictException;
import com.ecommerce.backend.exception.ErrorCode;
import com.ecommerce.backend.exception.ResourceNotFoundException;
import com.ecommerce.backend.service.CategoryService;
import com.ecommerce.backend.service.ProductService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(CategoryController.class)
class CategoryControllerTest {

    private static final UUID ID = UUID.randomUUID();
    private static final UUID PARENT_ID = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CategoryService categoryService;

    @MockitoBean
    private ProductService productService;

    @Test
    void createReturns201WithLocation() throws Exception {
        when(categoryService.create(new CategoryRequest("Books", "All books", PARENT_ID)))
                .thenReturn(new CategoryResponse(ID, "Books", "All books", PARENT_ID));

        mockMvc.perform(post("/api/categories").contentType(APPLICATION_JSON).content("""
                        {"name": "Books", "description": "All books", "parentId": "%s"}""".formatted(PARENT_ID)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/categories/" + ID)))
                .andExpect(jsonPath("$.id").value(ID.toString()))
                .andExpect(jsonPath("$.name").value("Books"))
                .andExpect(jsonPath("$.description").value("All books"))
                .andExpect(jsonPath("$.parentId").value(PARENT_ID.toString()));
    }

    @Test
    void createReportsEveryInvalidField() throws Exception {
        String body = """
                {"name": " ", "description": "%s"}""".formatted("x".repeat(1001));

        mockMvc.perform(post("/api/categories").contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.path").value("/api/categories"))
                .andExpect(jsonPath("$.violations.length()").value(2))
                .andExpect(jsonPath("$.violations[0].field").value("description"))
                .andExpect(jsonPath("$.violations[1].field").value("name"));
        verifyNoInteractions(categoryService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Bo\\u0000oks", "Books \\ud83d"})
    void createRejectsCharactersThatPostgresCannotStore(String name) throws Exception {
        mockMvc.perform(post("/api/categories").contentType(APPLICATION_JSON)
                        .content("{\"name\": \"%s\"}".formatted(name)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations[0].message").value("must not contain null or invalid characters"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "\\t\\n", "\\u00a0", "\\u2003", "\\u200b"})
    void createRejectsInvisibleNames(String name) throws Exception {
        mockMvc.perform(post("/api/categories").contentType(APPLICATION_JSON)
                        .content("{\"name\": \"%s\"}".formatted(name)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations.length()").value(1))
                .andExpect(jsonPath("$.violations[0].message").value("must not be blank"));
        verifyNoInteractions(categoryService);
    }

    @Test
    void updateRejectsMisspelledFieldInsteadOfDetachingCategory() throws Exception {
        mockMvc.perform(put("/api/categories/{id}", ID).contentType(APPLICATION_JSON).content("""
                        {"name": "Books", "parentID": "%s"}""".formatted(PARENT_ID)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        verifyNoInteractions(categoryService);
    }

    @Test
    void listUsesDefaultPagination() throws Exception {
        when(categoryService.list(new PageQuery(0, 20))).thenReturn(
                new PageResponse<>(List.of(new CategoryResponse(ID, "Books", null, null)), 0, 20, 1, 1));

        mockMvc.perform(get("/api/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(ID.toString()))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"page=-1", "size=0", "size=101", "page=2147483647", "page=abc"})
    void listRejectsInvalidPagination(String query) throws Exception {
        String field = query.substring(0, query.indexOf('='));

        mockMvc.perform(get("/api/categories?" + query))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.violations[0].field").value(field));
    }

    @Test
    void bindingErrorsDoNotNameJavaTypes() throws Exception {
        mockMvc.perform(get("/api/categories?page=abc"))
                .andExpect(jsonPath("$.violations[0].message").value("has an invalid value"));
    }

    @Test
    void hierarchyIsSerializedAsNestedTree() throws Exception {
        CategoryHierarchyResponse child = new CategoryHierarchyResponse(ID, "Novels", null, List.of(), false);
        when(categoryService.getHierarchy(PARENT_ID))
                .thenReturn(new CategoryHierarchyResponse(PARENT_ID, "Books", null, List.of(child), false));

        mockMvc.perform(get("/api/categories/{id}/hierarchy", PARENT_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Books"))
                .andExpect(jsonPath("$.children[0].name").value("Novels"))
                .andExpect(jsonPath("$.children[0].children").isEmpty());
    }

    @Test
    void missingCategoryReturns404() throws Exception {
        when(categoryService.get(ID)).thenThrow(new ResourceNotFoundException("Category", ID));

        mockMvc.perform(get("/api/categories/{id}", ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Category not found: " + ID))
                .andExpect(jsonPath("$.path").value("/api/categories/" + ID))
                .andExpect(jsonPath("$.violations").doesNotExist());
    }

    @Test
    void invalidUuidReturns400() throws Exception {
        mockMvc.perform(get("/api/categories/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.message").value("Parameter 'id' has an invalid value"));
    }

    @Test
    void cycleReturns409() throws Exception {
        when(categoryService.update(eq(ID), any()))
                .thenThrow(new ConflictException(ErrorCode.CATEGORY_CYCLE, "Cycle"));

        mockMvc.perform(put("/api/categories/{id}", ID).contentType(APPLICATION_JSON).content("""
                        {"name": "Books", "parentId": "%s"}""".formatted(ID)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATEGORY_CYCLE"));
    }

    @Test
    void deleteReturns204() throws Exception {
        mockMvc.perform(delete("/api/categories/{id}", ID)).andExpect(status().isNoContent());

        verify(categoryService).delete(ID);
    }

    @Test
    void associationEndpointsPassCategoryAndProductInOrder() throws Exception {
        UUID productId = UUID.randomUUID();

        mockMvc.perform(put("/api/categories/{c}/products/{p}", ID, productId)).andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/categories/{c}/products/{p}", ID, productId)).andExpect(status().isNoContent());

        verify(productService).addToCategory(ID, productId);
        verify(productService).removeFromCategory(ID, productId);
    }

    @Test
    void duplicateAssociationReturns409() throws Exception {
        UUID productId = UUID.randomUUID();
        doThrow(new ConflictException(ErrorCode.DUPLICATE_ASSOCIATION, "Already associated"))
                .when(productService).addToCategory(ID, productId);

        mockMvc.perform(put("/api/categories/{c}/products/{p}", ID, productId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_ASSOCIATION"));
    }
}
