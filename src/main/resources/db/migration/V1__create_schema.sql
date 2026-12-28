CREATE TABLE categories (
    id          UUID          NOT NULL,
    name        VARCHAR(100)  NOT NULL,
    description VARCHAR(1000),
    parent_id   UUID,
    CONSTRAINT pk_categories PRIMARY KEY (id),
    CONSTRAINT fk_categories_parent FOREIGN KEY (parent_id) REFERENCES categories (id),
    CONSTRAINT ck_categories_not_own_parent CHECK (parent_id <> id)
);

CREATE INDEX ix_categories_parent_id ON categories (parent_id);

CREATE TABLE products (
    id             UUID           NOT NULL,
    name           VARCHAR(255)   NOT NULL,
    price          NUMERIC(12, 2) NOT NULL,
    stock_quantity INTEGER        NOT NULL,
    CONSTRAINT pk_products PRIMARY KEY (id),
    CONSTRAINT ck_products_price_positive CHECK (price > 0),
    CONSTRAINT ck_products_stock_not_negative CHECK (stock_quantity >= 0)
);

CREATE TABLE product_categories (
    product_id  UUID NOT NULL,
    category_id UUID NOT NULL,
    CONSTRAINT pk_product_categories PRIMARY KEY (product_id, category_id),
    CONSTRAINT fk_product_categories_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT fk_product_categories_category FOREIGN KEY (category_id) REFERENCES categories (id)
);

CREATE INDEX ix_product_categories_category_id ON product_categories (category_id);

CREATE TABLE carts (
    id         UUID                     NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_carts PRIMARY KEY (id)
);

CREATE TABLE cart_items (
    id         UUID           NOT NULL,
    cart_id    UUID           NOT NULL,
    product_id UUID           NOT NULL,
    quantity   INTEGER        NOT NULL,
    unit_price NUMERIC(12, 2) NOT NULL,
    CONSTRAINT pk_cart_items PRIMARY KEY (id),
    CONSTRAINT uk_cart_items_cart_product UNIQUE (cart_id, product_id),
    CONSTRAINT fk_cart_items_cart FOREIGN KEY (cart_id) REFERENCES carts (id),
    CONSTRAINT fk_cart_items_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT ck_cart_items_quantity_positive CHECK (quantity > 0),
    CONSTRAINT ck_cart_items_unit_price_positive CHECK (unit_price > 0)
);

CREATE INDEX ix_cart_items_product_id ON cart_items (product_id);
