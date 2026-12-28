package com.ecommerce.backend.controller;

import java.net.URI;
import java.util.UUID;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

final class Locations {

    private Locations() {
    }

    static URI ofCreated(UUID id) {
        return ServletUriComponentsBuilder.fromCurrentRequestUri().path("/{id}").build(id);
    }
}
