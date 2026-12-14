CREATE TABLE sales (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    payment_method VARCHAR(30) NOT NULL CHECK (payment_method IN ('CASH', 'BANK_TRANSFER', 'CARD')),
    total NUMERIC(32, 2) NOT NULL CHECK (total > 0),
    registered_at TIMESTAMP WITH TIME ZONE NOT NULL,
    registered_by VARCHAR(100) NOT NULL
);

CREATE TABLE sale_items (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sale_id BIGINT NOT NULL REFERENCES sales(id),
    product_id BIGINT NOT NULL REFERENCES products(id),
    product_code VARCHAR(50) NOT NULL,
    product_name VARCHAR(255) NOT NULL,
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    unit_price NUMERIC(19, 2) NOT NULL CHECK (unit_price > 0),
    UNIQUE (sale_id, product_id)
);

ALTER TABLE stock_movements
    ADD COLUMN sale_id BIGINT REFERENCES sales(id),
    DROP CONSTRAINT ck_stock_movements_type,
    DROP CONSTRAINT ck_stock_movements_result,
    ADD CONSTRAINT ck_stock_movements_type
        CHECK (type IN ('INITIAL_LOAD', 'ENTRY', 'ADJUSTMENT_IN', 'ADJUSTMENT_OUT', 'SALE')),
    ADD CONSTRAINT ck_stock_movements_result CHECK (
        (type IN ('INITIAL_LOAD', 'ENTRY', 'ADJUSTMENT_IN') AND resulting_stock::BIGINT = previous_stock::BIGINT + quantity)
        OR (type IN ('ADJUSTMENT_OUT', 'SALE') AND resulting_stock::BIGINT = previous_stock::BIGINT - quantity)
    ),
    ADD CONSTRAINT ck_stock_movements_sale CHECK ((type = 'SALE') = (sale_id IS NOT NULL)),
    ADD CONSTRAINT fk_stock_movements_sale_item FOREIGN KEY (sale_id, product_id)
        REFERENCES sale_items(sale_id, product_id),
    ADD CONSTRAINT uq_stock_movements_sale_product UNIQUE (sale_id, product_id);
