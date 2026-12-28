package com.ecommerce.backend.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** Main user journeys from HTTP to the database. */
@IntegrationTest
class ApiIT {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void merchantOrganizesProductsInNestedCategories() throws Exception {
        String electronics = create("/api/categories", "{\"name\": \"Electronics\"}");
        String computers = create("/api/categories",
                "{\"name\": \"Computers\", \"parentId\": \"%s\"}".formatted(electronics));
        String laptop = create("/api/products", "{\"name\": \"Laptop\", \"price\": 999.99, \"stockQuantity\": 5}");
        String association = "/api/categories/" + computers + "/products/" + laptop;

        mockMvc.perform(put(association)).andExpect(status().isNoContent());
        mockMvc.perform(put(association)).andExpect(status().isConflict());
        mockMvc.perform(get("/api/categories/{id}/products", computers))
                .andExpect(jsonPath("$.content[0].name").value("Laptop"));
        mockMvc.perform(get("/api/categories/hierarchy"))
                .andExpect(jsonPath("$[0].children[0].name").value("Computers"));
        mockMvc.perform(put("/api/categories/{id}", electronics).contentType(APPLICATION_JSON)
                        .content("{\"name\": \"Electronics\", \"parentId\": \"%s\"}".formatted(computers)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATEGORY_CYCLE"));
        mockMvc.perform(delete("/api/categories/{id}", computers))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_EMPTY"));
    }

    @Test
    void customerFillsCart() throws Exception {
        String laptop = create("/api/products", "{\"name\": \"Laptop\", \"price\": 999.99, \"stockQuantity\": 10}");
        String mouse = create("/api/products", "{\"name\": \"Mouse\", \"price\": 19.90, \"stockQuantity\": 50}");
        String cart = "/api/carts/" + create("/api/carts", "");

        mockMvc.perform(post(cart + "/items").contentType(APPLICATION_JSON).content(line(laptop, 7)))
                .andExpect(status().isOk());
        mockMvc.perform(post(cart + "/items").contentType(APPLICATION_JSON).content(line(laptop, 4)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
        mockMvc.perform(put(cart + "/items/" + laptop).contentType(APPLICATION_JSON).content("{\"quantity\": 1}"))
                .andExpect(status().isOk());
        mockMvc.perform(post(cart + "/items/bulk").contentType(APPLICATION_JSON)
                        .content("{\"items\": [%s, %s]}".formatted(line(mouse, 1), line(mouse, 2))))
                .andExpect(status().isOk());
        mockMvc.perform(get(cart))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[1].quantity").value(3))
                .andExpect(jsonPath("$.items[1].subtotal").value(59.70))
                .andExpect(jsonPath("$.total").value(1059.69));
        mockMvc.perform(delete("/api/products/{id}", laptop))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_IN_USE"));
        mockMvc.perform(delete(cart + "/items/" + laptop)).andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/products/{id}", laptop)).andExpect(status().isNoContent());
    }

    @Test
    void homePageOpensSwagger() throws Exception {
        mockMvc.perform(get("/")).andExpect(redirectedUrl("/swagger-ui.html"));
    }

    @Test
    void openApiDocumentDescribesSuccessAndErrorsOfEveryOperation() throws Exception {
        String document = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        List<Map<String, Object>> responsesByOperation = JsonPath.read(document, "$.paths.*.*.responses");
        assertThat(responsesByOperation).isNotEmpty()
                .allSatisfy(responses -> assertThat(responses.keySet()).anyMatch(status -> status.startsWith("2")));
        assertThat(JsonPath.<Map<String, Object>>read(
                document, "$.paths['/api/carts/{cartId}/items/bulk'].post.responses"))
                .containsOnlyKeys("200", "400", "404", "409");
        assertThat(JsonPath.<List<String>>read(document, "$.paths.*.*.responses.409.content.*.schema.$ref"))
                .isNotEmpty().containsOnly("#/components/schemas/ErrorResponse");
    }

    private String create(String path, String body) throws Exception {
        String response = mockMvc.perform(post(path).contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.id");
    }

    private static String line(String productId, int quantity) {
        return "{\"productId\": \"%s\", \"quantity\": %d}".formatted(productId, quantity);
    }
}
