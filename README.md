# E-commerce backend

REST API for a product catalog (nested categories, products) and shopping carts.

**Stack:** Java 21, Spring Boot 3.5 (Web, Data JPA, Validation), Hibernate, PostgreSQL 16, Flyway, springdoc-openapi,
Maven, JUnit 5, Mockito, MockMvc, Testcontainers.

## Getting started

Prerequisites: JDK 21 and Docker with Compose. Maven is optional, `./mvnw` downloads it.

```bash
cp .env.example .env          # database settings, shared by Compose and the application
docker compose up -d --wait   # PostgreSQL on localhost:5432
./mvnw spring-boot:run        # applies the Flyway migrations, then listens on port 8080
```

- Swagger UI: http://localhost:8080/swagger-ui.html
- OpenAPI document: http://localhost:8080/v3/api-docs

Run the application from the project root so that it finds `.env`. Environment variables of the same names also work.

## Tests

```bash
./mvnw test            # unit and controller tests, no Docker needed
./mvnw clean verify    # adds the *IT integration tests, which start PostgreSQL with Testcontainers (Docker required)
```

| Suite | What it checks |
|---|---|
| `service/*Test` | Business rules, with mocked repositories |
| `controller/*Test` | HTTP contract with MockMvc: statuses, validation, JSON, error bodies |
| `integration/*IT` | Real PostgreSQL: mappings, constraints, rollback, query counts, concurrent requests, full API journeys |

## Architecture

Layered: `controller` → `service` → `repository`, with `dto`, `entity`, `mapper`, `exception` and `config` packages.

- Controllers only handle HTTP. Services own the transactions and return DTOs, so no entity leaves its transaction
  (`open-in-view` is off).
- Entities protect their own invariants (price, stock, price snapshot).
- `GlobalExceptionHandler` turns every error into the same JSON body.

### Database

```
categories 1 ──── * categories           parent_id, nullable
categories * ──── * products             product_categories, owned by Product
carts      1 ──── * cart_items           cascade and orphan removal
products   1 ──── * cart_items           no cascade
```

The schema is created by Flyway and Hibernate only validates it. Foreign keys never cascade. Constraints back the main
rules: one item per cart and product, positive price and quantity, non-negative stock, no category as its own parent.

## Business rules and design decisions

**Categories**
- Nesting is unlimited. A category cannot be moved under itself or a descendant; the check is a recursive query, run
  under a lock so that two simultaneous moves cannot create a cycle.
- A category with subcategories or products cannot be deleted.
- `PUT` replaces the category: omitting `parentId` moves it to the top level.
- A hierarchy response shows up to 100 levels below its root. A node with deeper levels has `"truncated": true`;
  request its own hierarchy to continue. Without this, very deep trees could not be serialized to JSON.

**Products**
- A product in a cart cannot be deleted. Deleting any other product removes its category associations.
- Associating a product twice with the same category returns 409.

**Carts**
- The unit price is captured when a product is first added, and later price changes do not affect it. Adding more of
  the same product keeps the original price. `currentPrice` is returned for comparison only.
- Stock is checked against the final quantity: what is already in the cart plus what is requested.
- A bulk request is applied entirely or not at all, and accepts 1 to 100 lines. Lines for the same product are summed.
- Each modification locks the cart row, then the product rows in id order. The product lock is shared: it freezes price
  and stock during the check without making other carts wait.
- Adding to a cart does not reserve stock.

**Requests**
- Unknown JSON fields are rejected, so a misspelled `parentId` cannot silently detach a category.
- JSON bodies are limited to 256 KB, pages to 100 elements. Lists are sorted by name.

## Endpoints

| Method | Path | Success |
|---|---|---|
| POST | `/api/categories` | 201 |
| GET | `/api/categories?page=0&size=20` | 200 |
| GET | `/api/categories/hierarchy` | 200 |
| GET / PUT / DELETE | `/api/categories/{id}` | 200 / 200 / 204 |
| GET | `/api/categories/{id}/hierarchy` | 200 |
| GET | `/api/categories/{id}/children?page=0&size=20` | 200 |
| GET | `/api/categories/{id}/products?page=0&size=20` | 200 |
| PUT / DELETE | `/api/categories/{categoryId}/products/{productId}` | 204 |
| POST | `/api/products` | 201 |
| GET | `/api/products?page=0&size=20` | 200 |
| GET / PUT / DELETE | `/api/products/{id}` | 200 / 200 / 204 |
| POST | `/api/carts` | 201 |
| GET | `/api/carts/{cartId}` | 200 |
| POST | `/api/carts/{cartId}/items` | 200 |
| POST | `/api/carts/{cartId}/items/bulk` | 200 |
| PUT / DELETE | `/api/carts/{cartId}/items/{productId}` | 200 / 204 |

Errors: 400 for invalid requests, 404 for missing resources, 409 for conflicts with existing data.

### Examples

```bash
curl -X POST localhost:8080/api/products -H 'Content-Type: application/json' \
  -d '{"name": "Laptop", "price": 999.90, "stockQuantity": 10}'
```
```json
{"id": "b3ae7be5-54c5-4014-b341-4bede3f1bd02", "name": "Laptop", "price": 999.90, "stockQuantity": 10, "categories": []}
```

```bash
curl -X POST localhost:8080/api/carts/{cartId}/items -H 'Content-Type: application/json' \
  -d '{"productId": "b3ae7be5-54c5-4014-b341-4bede3f1bd02", "quantity": 7}'
```
```json
{
  "id": "c402b35f-28b2-47a8-a716-f5fb509e3f8e",
  "createdAt": "2026-12-28T12:01:42.725373Z",
  "updatedAt": "2026-12-28T12:01:42.869211Z",
  "items": [
    {
      "productId": "b3ae7be5-54c5-4014-b341-4bede3f1bd02",
      "productName": "Laptop",
      "currentPrice": 999.90,
      "unitPrice": 999.90,
      "quantity": 7,
      "subtotal": 6999.30
    }
  ],
  "total": 6999.30
}
```

Adding 4 more to the same cart exceeds the stock of 10:
```json
{
  "timestamp": "2026-12-28T12:01:42.918966731Z",
  "status": 409,
  "code": "INSUFFICIENT_STOCK",
  "message": "Insufficient stock for product b3ae7be5-54c5-4014-b341-4bede3f1bd02: requested 11, available 10",
  "path": "/api/carts/c402b35f-28b2-47a8-a716-f5fb509e3f8e/items"
}
```

Bulk body: `{"items": [{"productId": "...", "quantity": 1}, {"productId": "...", "quantity": 2}]}`

## Known limitations

- There is no authentication and no cart ownership: anyone who knows a cart id can read and modify it, and the catalog
  endpoints are open. Do not expose the API publicly as it is.
- Carts never expire and cannot be deleted, so an abandoned cart keeps its products from being deleted.
- When two merchants update the same product or category at the same time, the last update wins.
- `/api/categories/hierarchy` loads every category. It suits a catalog of a few thousand categories.
- Category names are not required to be unique.
- Prices have no currency.
