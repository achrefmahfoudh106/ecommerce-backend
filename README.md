# E-commerce backend

A REST API to manage a product catalog and shopping carts. Categories nest without limit, products belong to several
categories, and carts keep the price at which each product was added.

Java 21, Spring Boot 3.5, Spring Data JPA, PostgreSQL 16, Flyway, springdoc-openapi, Maven. Tests use JUnit 5, Mockito,
MockMvc and Testcontainers.

## Start

You need Git and Docker with Compose v2. Ports 8080 and 5433 must be free.

```bash
git clone https://github.com/achrefmahfoudh106/ecommerce-backend.git
cd ecommerce-backend
docker compose up --build --detach --wait
```

The command returns when the API is ready. The first build downloads dependencies and takes a few minutes.

| | |
|---|---|
| Swagger UI | http://localhost:8080/swagger-ui.html |
| OpenAPI document | http://localhost:8080/v3/api-docs |
| API | http://localhost:8080/api |
| PostgreSQL | `localhost:5433`, database, user and password `ecommerce` |

Logs: `docker compose logs app`. Stop and erase the data: `docker compose down --volumes`.

To change a port or the credentials, copy `.env.example` to `.env` and edit it before the first start.

To run the application outside Docker, with JDK 21: `docker compose up --detach --wait postgres`, then
`./mvnw spring-boot:run`.

## Try it

Run the four scenarios in order in one terminal (bash or zsh, Git Bash on Windows). First define two helpers:

```bash
call() { curl -s -w '\n[HTTP %{http_code}]\n' -X "$1" "http://localhost:8080/api$2" -H 'Content-Type: application/json' -d "$3"; }
new_id() { grep -o '"id":"[^"]*"' | head -n 1 | cut -d '"' -f 4; }
```

### 1. Create a catalog

```bash
ELECTRONICS=$(call POST /categories '{"name": "Electronics"}' | new_id)
COMPUTERS=$(call POST /categories "{\"name\": \"Computers\", \"parentId\": \"$ELECTRONICS\"}" | new_id)
AUDIO=$(call POST /categories "{\"name\": \"Audio\", \"parentId\": \"$ELECTRONICS\"}" | new_id)
LAPTOP=$(call POST /products '{"name": "Laptop", "price": 999.90, "stockQuantity": 10}' | new_id)
HEADSET=$(call POST /products '{"name": "Headset", "price": 59.99, "stockQuantity": 25}' | new_id)
call PUT /categories/$COMPUTERS/products/$LAPTOP
call PUT /categories/$COMPUTERS/products/$HEADSET
call PUT /categories/$AUDIO/products/$HEADSET
call GET /categories/$ELECTRONICS/hierarchy
call GET /categories/$COMPUTERS/products
```

The associations return 204. The hierarchy shows Audio and Computers under Electronics. Computers contains both products,
and the headset lists its two categories.

### 2. Break the rules

```bash
call PUT /categories/$ELECTRONICS "{\"name\": \"Electronics\", \"parentId\": \"$COMPUTERS\"}"
call POST /products '{"name": " ", "price": 10.999, "stockQuantity": -1}'
call DELETE /categories/$ELECTRONICS
call DELETE /categories/$AUDIO
```

| Request | Response |
|---|---|
| Move Electronics under its own child | 409 `CATEGORY_CYCLE` |
| Create an invalid product | 400 `VALIDATION_FAILED`, with one entry per invalid field |
| Delete a category with subcategories | 409 `CATEGORY_NOT_EMPTY` |
| Delete a category with products | 409 `CATEGORY_NOT_EMPTY` |

All errors have the same shape:

```json
{
  "timestamp": "2026-12-28T12:01:42.918966731Z",
  "status": 409,
  "code": "CATEGORY_NOT_EMPTY",
  "message": "Category still has subcategories: 4556976b-6f9c-4225-bf01-9d4789404876",
  "path": "/api/categories/4556976b-6f9c-4225-bf01-9d4789404876"
}
```

### 3. Fill a cart

```bash
CART=$(call POST /carts | new_id)
call POST /carts/$CART/items/bulk "{\"items\": [{\"productId\": \"$LAPTOP\", \"quantity\": 1}, {\"productId\": \"$HEADSET\", \"quantity\": 2}]}"
call POST /carts/$CART/items "{\"productId\": \"$LAPTOP\", \"quantity\": 1}"
call PUT /carts/$CART/items/$HEADSET '{"quantity": 3}'
call DELETE /carts/$CART/items/$HEADSET
call GET /carts/$CART
```

| Step | Cart | Total |
|---|---|---|
| Add several products | 1 laptop, 2 headsets | 1119.88 |
| Add another laptop | 2 laptops, 2 headsets | 2119.78 |
| Set the headsets to 3 | 2 laptops, 3 headsets | 2179.77 |
| Remove the headsets | 2 laptops | 1999.80 |

### 4. Check the edge cases

```bash
call PUT /products/$LAPTOP '{"name": "Laptop", "price": 1200.00, "stockQuantity": 10}'
call GET /carts/$CART
call POST /carts/$CART/items "{\"productId\": \"$LAPTOP\", \"quantity\": 9}"
call POST /carts/$CART/items/bulk "{\"items\": [{\"productId\": \"$HEADSET\", \"quantity\": 1}, {\"productId\": \"$LAPTOP\", \"quantity\": 9}]}"
call GET /carts/$CART
call DELETE /products/$LAPTOP
call DELETE /carts/$CART
call DELETE /products/$LAPTOP
```

- After the price change, the cart still totals 1999.80. The laptop shows `unitPrice` 999.90 and `currentPrice` 1200.00.
- Nine more laptops would make 11 with 10 in stock: 409 `INSUFFICIENT_STOCK`.
- The bulk request fails for the same reason, and the headset it listed first is not added.
- The laptop cannot be deleted while it is in a cart (409 `PRODUCT_IN_USE`), and can be once the cart is gone (204).

## Tests

```bash
./mvnw test            # unit and controller tests, JDK 21 only
./mvnw clean verify    # the same, plus integration tests on PostgreSQL, Docker required
```

The integration tests (`*IT`) cover the migration, constraints, rollback, query counts, concurrent requests and complete
HTTP workflows.

## Design

Controllers handle HTTP, services hold the transactions and return DTOs, repositories access the data. Entities protect
their own invariants, such as a positive price.

```
categories 1 ── * categories       parent_id
categories * ── * products         product_categories
carts      1 ── * cart_items       deleted with the cart
products   1 ── * cart_items       a product in a cart cannot be deleted
```

Flyway creates the schema from `src/main/resources/db/migration` and Hibernate only validates it.

[docs/decisions.md](docs/decisions.md) explains the main choices, the alternatives and their limits: architecture, price
snapshots, locking, cycle prevention, deletions, bulk requests, tests and indexes.

Three behaviors to know when calling the API:

- `PUT` replaces the resource. Omitting `parentId` moves a category to the top level.
- Unknown JSON fields are rejected, so a misspelled `parentId` cannot do that by accident.
- Lists are paginated with `page` and `size` (20 by default, 100 at most) and sorted by name.

## Known limitations

- There is no authentication and no cart ownership: anyone with a cart id can use the cart.
- Adding to a cart does not reserve stock.
- Carts do not expire.
- When two requests update the same product or category, the last one wins.
- The full category hierarchy is returned without pagination.
- Prices have no currency.
