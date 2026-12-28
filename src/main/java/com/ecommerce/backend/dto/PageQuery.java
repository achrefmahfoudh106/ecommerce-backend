package com.ecommerce.backend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** Results are always sorted by name, then by id so that pages never overlap. */
public record PageQuery(@Min(0) @Max(1_000_000) Integer page, @Min(1) @Max(100) Integer size) {

    private static final int DEFAULT_SIZE = 20;
    private static final Sort SORT = Sort.by("name", "id");

    public PageQuery {
        page = page == null ? 0 : page;
        size = size == null ? DEFAULT_SIZE : size;
    }

    public Pageable toPageable() {
        return PageRequest.of(page, size, SORT);
    }
}
