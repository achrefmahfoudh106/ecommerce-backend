# Design decisions

## 1. A cart keeps the price captured when the product was first added

**Problem.** A merchant can change a price while the product sits in carts.

**Choice.** `CartItem.unitPrice` is copied from the product on the first addition and never updated. Totals are computed
from it on each read and are not stored. Adding more of the same product keeps the first price.

**Alternatives.** Reading `Product.price` makes a cart total change without any customer action. Creating a second line at
the new price breaks the rule of one line per product. Refreshing the price on each addition would change the price of
units already in the cart.

**Limits.** A customer can keep an old price indefinitely. The response includes `currentPrice` so that a client can show
the difference. A checkout step would have to decide which price applies.

## 2. Cart changes lock the cart, then the products

**Problem.** Two simultaneous additions of 6 units, with 10 in stock, could each see enough stock. They could also each
insert a line for the same product.

**Choice.** Every cart change takes an exclusive lock on the cart row, then a shared lock on the product rows in id order.
The cart lock makes changes to one cart run one after the other. The product lock freezes price and stock during the
check. The fixed order prevents deadlocks between overlapping bulk requests. A unique constraint on
`(cart_id, product_id)` remains as a safety net.

**Alternatives.** Optimistic locking with `@Version` would reject ordinary double clicks and require retries. An exclusive
product lock would make all carts containing a popular product wait for each other, although carts never write stock.

**Limits.** A blocked request waits up to 5 seconds, then gets a 409. Stock is checked, not reserved: two different carts
can each hold the last unit. If a checkout later decrements stock, it will need the exclusive lock.

## 3. Moving a category takes a global lock

**Problem.** Moving A under B while someone moves B under A: each request sees a valid tree, and together they create a
cycle that no later request can reach from a root.

**Choice.** An update with a parent first takes a PostgreSQL advisory lock, then checks the ancestors of the new parent
with a recursive query. The lock is released at commit.

**Alternatives.** Locking the rows of both branches needs a consistent order across a tree that is changing. The
`SERIALIZABLE` isolation level also works, but callers must retry failed transactions. A foreign key or check constraint
cannot detect an indirect cycle.

**Limits.** Moves run one at a time, which is fine for merchant edits. The lock is specific to PostgreSQL.

## 4. The tree is an adjacency list read with recursive queries

**Problem.** Nesting must be unlimited, and reading one category must not load the whole catalog.

**Choice.** A `parent_id` column. The ancestor check and the subtree are each one recursive query. A response shows 100
levels below its root and marks deeper nodes as `truncated`, because JSON parsers refuse very deep documents.

**Alternatives.** A materialized path or closure table reads faster, but every move rewrites many rows. Walking
`getChildren()` in Java costs one query per node.

**Limits.** `GET /api/categories/hierarchy` returns all categories without pagination.

## 5. Deletions are refused rather than cascaded

**Problem.** Deleting a category or product must not silently remove subcategories, products or cart lines.

**Choice.** The service checks and answers 409 with a specific code. No foreign key cascades, so the database refuses the
deletion if a concurrent request adds a reference after the check. Only `Cart` cascades to its items.

**Alternatives.** Cascading loses data the caller did not mention. Soft deletion keeps history but adds a filter to every
query, and nothing here needs the history.

**Limits.** Carts do not expire. An abandoned cart holds its products until it is deleted with `DELETE /api/carts/{id}`.

## 6. Bulk additions sum repeated products and apply all or nothing

**Problem.** A request can list the same product twice, and one bad line must not leave a half-filled cart.

**Choice.** Quantities are summed per product, all checks run, then the cart is changed, in one transaction. Lines are
limited to 100.

**Alternatives.** Rejecting duplicates is stricter, but adding the same product twice one by one already sums. Reporting a
result per line would allow partial success, which the requirements exclude.

**Limits.** An error names the first product without enough stock, not all of them.

## 7. Integration tests use PostgreSQL, not H2

**Problem.** The locks, the recursive queries, the check constraints and the migration are PostgreSQL behavior.

**Choice.** Testcontainers starts PostgreSQL 16, the version used by Docker Compose. Concurrency tests hold a transaction
open, check that the second request waits, then commit. They do not rely on lucky timing.

**Alternatives.** H2 has no advisory locks and handles row locks differently. Mocked repositories cannot show that a query
works.

**Limits.** `mvn verify` needs Docker. `mvn test` does not.

## 8. No index on names

**Problem.** Lists are sorted by name, then id, which suggests an index.

**Choice.** None for now. With 100,000 products, PostgreSQL 16 returned the first page in about 13 ms without an index and
under 1 ms with one. The count needed for the page total took about 9 ms either way. Foreign keys used by lookups are
indexed.

**Alternatives.** An index on `(name, id)` would be the first step for a much larger catalog, followed by pages without a
total.

**Limits.** These are single measurements on one machine. Pages far into a large list get slower.

## 9. Three layers, without ports and adapters

**Problem.** The rules must be testable and must not depend on HTTP, without more structure than three resources need.

**Choice.** Controllers call services, services call Spring Data repositories. No class in `service`, `entity`,
`mapper` or `repository` imports Spring MVC or a servlet type. Entities protect the rules they can check alone (price, stock,
snapshot). Services protect the rules that need a query or a lock.

**Alternatives.** A hexagonal structure would add a port and an adapter for each repository, and a second model mapped to the
JPA entities. It pays off when the domain has several entry points or may change its storage. Here the most
delicate rules depend on row locks and recursive queries, so a persistence-neutral port would hide what matters.

**Limits.** Entities are JPA classes, so replacing JPA would touch them. If checkout, payment or stock reservation were
added, separating those modules would come before separating layers.

## 10. Association changes lock the product, product edits do not

**Problem.** When a product leaves its last known category, Hibernate runs `DELETE ... WHERE product_id = ?`. If another
request added a category just before, that association disappeared although both requests had succeeded. In a test
with 2,000 pairs of simultaneous requests, 300 associations were lost.

**Choice.** Adding or removing a category first locks the product row, then reads its categories. The same test then lost
none.

**Alternatives.** Mapping the association as its own entity gives one `DELETE` per row, at the cost of another entity and
repository for a link without attributes.

**Limits.** `PUT /api/products/{id}` still replaces the whole product. If two merchants load the same product and save in
turn, the second save overwrites the first. An `ETag` checked with `If-Match` would detect it. It was left out because the
requirements define no conflict behavior between merchants.
