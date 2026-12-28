# E-commerce backend

[![Build](https://github.com/achrefmahfoudh106/ecommerce-backend/actions/workflows/build.yml/badge.svg)](https://github.com/achrefmahfoudh106/ecommerce-backend/actions/workflows/build.yml)

The server side of an online shop. It stores categories, products and shopping carts, and enforces rules such as "a cart
cannot hold more than the stock". You try it from a web page called Swagger, where every action has a form and a button.
No programming knowledge is needed.

## 1. Install Git and Docker Desktop

Nothing else is needed. PostgreSQL and Java run inside Docker.

1. Download [Git](https://git-scm.com/downloads) and install it with the default options.
2. Download [Docker Desktop](https://www.docker.com/products/docker-desktop/), install it, and restart the computer if asked.
3. Open Docker Desktop and wait until it shows **Engine running**. Keep it open.

## 2. Start the project

1. Open a terminal. On Windows, press the Windows key, type `cmd` and press Enter. On macOS, open the **Terminal** app.
2. Copy the project to your computer:

   ```bash
   git clone https://github.com/achrefmahfoudh106/ecommerce-backend.git
   ```

3. Go into its folder:

   ```bash
   cd ecommerce-backend
   ```

4. Start it:

   ```bash
   docker compose up --build --detach --wait
   ```

5. Wait until the terminal accepts typing again. The first time takes a few minutes. The last lines say `Healthy`.
6. Open **http://localhost:8080** in your browser. The Swagger page appears.

To stop, run `docker compose down` in the same terminal. Your data is kept. To erase it too, run
`docker compose down --volumes`.

| Problem | Solution |
|---|---|
| `Cannot connect to the Docker daemon`, or an error that mentions `docker_engine` or `dockerDesktopLinuxEngine` | Docker Desktop is not running. Open it, wait for **Engine running**, and try again. |
| `git` is not recognized | Close the terminal and open a new one after installing Git. |
| `no configuration file provided` | The terminal is in the wrong folder. Run `cd ecommerce-backend` and try again. |
| `port is already allocated`, or `bind` | Another program uses the port. Copy `.env.example`, name the copy `.env`, change `SERVER_PORT` to 8081 or `DB_PORT` to 5434, and start again. |

## 3. How to use the page

Every colored line is an action. Click **POST /api/categories** to open it:

![An action in Swagger, with the four places to look at](docs/images/swagger.png)

1. **The box** contains what you send. To change it, click in it, press Ctrl+A (Cmd+A on a Mac), and paste.
2. **Execute** sends it.
3. **Code** is the answer. A number starting with 2 means it worked. 400, 404 and 409 mean the request was refused.
4. **id** is the reference the shop gave to what you created. Copy it without the quotes. You will need it.

Look at the answer under **Server response**. The examples further down the page never change.

## 4. Try the four scenarios

Do them in order. Open the action, fill it in, click **Execute**, and compare the result.

Keep a notepad open for the ids. **A word in capitals, such as `LAPTOP`, means: put the id you saved under that name.** For
example, `"parentId": "ELECTRONICS"` becomes `"parentId": "75ba8b45-d1c6-4116-bc1f-b31b5a7ff3a7"`.

### Scenario 1: create a catalog

| | Action | Fill in | Result |
|---|---|---|---|
| 1 | `POST /api/categories` | `{"name": "Electronics"}` | 201. Save the id as ELECTRONICS. |
| 2 | `POST /api/categories` | `{"name": "Computers", "parentId": "ELECTRONICS"}` | 201. Save the id as COMPUTERS. |
| 3 | `POST /api/categories` | `{"name": "Audio", "parentId": "ELECTRONICS"}` | 201. Save the id as AUDIO. |
| 4 | `POST /api/products` | `{"name": "Laptop", "price": 999.90, "stockQuantity": 10}` | 201. Save the id as LAPTOP. |
| 5 | `POST /api/products` | `{"name": "Headset", "price": 59.99, "stockQuantity": 25}` | 201. Save the id as HEADSET. |
| 6 | `PUT /api/categories/{categoryId}/products/{productId}` | categoryId: `COMPUTERS`<br>productId: `LAPTOP` | 204. The laptop is in Computers. |
| 7 | `PUT /api/categories/{categoryId}/products/{productId}` | categoryId: `AUDIO`<br>productId: `HEADSET` | 204. The headset is in Audio. |
| 8 | `GET /api/categories/{id}/hierarchy` | id: `ELECTRONICS` | 200. `Audio` and `Computers` are inside `Electronics`. |
| 9 | `GET /api/categories/{id}/products` | id: `COMPUTERS` | 200. The list contains `Laptop`. |

### Scenario 2: break the rules

| | Action | Fill in | Result |
|---|---|---|---|
| 1 | `PUT /api/categories/{id}` | id: `ELECTRONICS`<br>`{"name": "Electronics", "parentId": "COMPUTERS"}` | 409 `CATEGORY_CYCLE`. A category cannot go inside its own child. |
| 2 | `POST /api/products` | `{"name": " ", "price": 10.999, "stockQuantity": -1}` | 400 `VALIDATION_FAILED`. The answer lists the three mistakes: `name`, `price` and `stockQuantity`. |
| 3 | `DELETE /api/categories/{id}` | id: `ELECTRONICS` | 409 `CATEGORY_NOT_EMPTY`. It still has subcategories. |
| 4 | `DELETE /api/categories/{id}` | id: `AUDIO` | 409 `CATEGORY_NOT_EMPTY`. It still has a product. |

### Scenario 3: use a cart

| | Action | Fill in | Result |
|---|---|---|---|
| 1 | `POST /api/carts` | Nothing | 201. Save the id as CART. |
| 2 | `POST /api/carts/{cartId}/items/bulk` | cartId: `CART`<br>`{"items": [{"productId": "LAPTOP", "quantity": 1}, {"productId": "HEADSET", "quantity": 2}]}` | 200. The total is `1119.88`. |
| 3 | `POST /api/carts/{cartId}/items` | cartId: `CART`<br>`{"productId": "LAPTOP", "quantity": 1}` | 200. There are 2 laptops and the total is `2119.78`. |
| 4 | `PUT /api/carts/{cartId}/items/{productId}` | cartId: `CART`<br>productId: `HEADSET`<br>`{"quantity": 3}` | 200. The total is `2179.77`. |
| 5 | `DELETE /api/carts/{cartId}/items/{productId}` | cartId: `CART`<br>productId: `HEADSET` | 204. The headsets are gone. |
| 6 | `GET /api/carts/{cartId}` | cartId: `CART` | 200. Only the laptops remain and the total is `1999.8`. |

### Scenario 4: price changes and stock limits

| | Action | Fill in | Result |
|---|---|---|---|
| 1 | `PUT /api/products/{id}` | id: `LAPTOP`<br>`{"name": "Laptop", "price": 1200, "stockQuantity": 10}` | 200. The laptop now costs `1200`. |
| 2 | `GET /api/carts/{cartId}` | cartId: `CART` | 200. The total is still `1999.8`: the cart keeps the price it had when the laptop was added. |
| 3 | `POST /api/carts/{cartId}/items` | cartId: `CART`<br>`{"productId": "LAPTOP", "quantity": 9}` | 409 `INSUFFICIENT_STOCK`. 2 in the cart plus 9 makes 11, and only 10 exist. |
| 4 | `POST /api/carts/{cartId}/items/bulk` | cartId: `CART`<br>`{"items": [{"productId": "HEADSET", "quantity": 1}, {"productId": "LAPTOP", "quantity": 9}]}` | 409 `INSUFFICIENT_STOCK`. One line is wrong, so nothing is added. |
| 5 | `GET /api/carts/{cartId}` | cartId: `CART` | 200. No headset was added and the total is still `1999.8`. |
| 6 | `DELETE /api/products/{id}` | id: `LAPTOP` | 409 `PRODUCT_IN_USE`. It is in a cart. |
| 7 | `DELETE /api/carts/{cartId}` | cartId: `CART` | 204. The cart is deleted. |
| 8 | `DELETE /api/products/{id}` | id: `LAPTOP` | 204. The laptop can be deleted now. |

---

# For developers

Java 21, Spring Boot 3.5, Spring Data JPA, PostgreSQL 16, Flyway, springdoc-openapi, Maven. Tests use JUnit 5, Mockito,
MockMvc and Testcontainers.

- OpenAPI document: http://localhost:8080/v3/api-docs
- PostgreSQL: `localhost:5433`, database, user and password `ecommerce`
- Logs: `docker compose logs app`
- Settings: copy `.env.example` to `.env` before the first start
- Outside Docker, with JDK 21: `docker compose up --detach --wait postgres`, then `./mvnw spring-boot:run`

## Tests

On Windows, write `mvnw` instead of `./mvnw`.

```bash
./mvnw test            # unit and controller tests, JDK 21 only
./mvnw clean verify    # the same, plus integration tests on PostgreSQL, Docker required
```

The integration tests (`*IT`) cover the migration, constraints, rollback, query counts, concurrent requests and complete
HTTP workflows. GitHub Actions runs them all on every push to `main` and every pull request.

## Design

Controllers handle HTTP, services hold the transactions and return DTOs, repositories access the data. Entities protect
their own invariants, such as a positive price.

```mermaid
erDiagram
    categories {
        uuid id PK
        varchar name
        varchar description "optional"
        uuid parent_id FK "empty at the top level"
    }
    products {
        uuid id PK
        varchar name
        numeric price "above 0"
        integer stock_quantity "0 or more"
    }
    product_categories {
        uuid product_id PK, FK
        uuid category_id PK, FK
    }
    carts {
        uuid id PK
        timestamptz created_at
        timestamptz updated_at
    }
    cart_items {
        uuid id PK
        uuid cart_id FK
        uuid product_id FK "once per cart"
        integer quantity "above 0"
        numeric unit_price "price when added"
    }

    categories |o--o{ categories : "parent of"
    categories ||--o{ product_categories : contains
    products ||--o{ product_categories : "belongs to"
    carts ||--o{ cart_items : contains
    products ||--o{ cart_items : "added as"
```

Deleting a cart deletes its items. A product in a cart cannot be deleted.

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
