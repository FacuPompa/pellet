CREATE TABLE stock_movements (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_id BIGINT NOT NULL REFERENCES products(id),
    type VARCHAR(30) NOT NULL,
    quantity INTEGER NOT NULL,
    reason VARCHAR(255) NOT NULL,
    registered_at TIMESTAMP WITH TIME ZONE NOT NULL,
    registered_by VARCHAR(100) NOT NULL,
    previous_stock INTEGER NOT NULL,
    resulting_stock INTEGER NOT NULL,
    CONSTRAINT ck_stock_movements_type CHECK (type IN ('INITIAL_LOAD', 'ENTRY', 'ADJUSTMENT_IN', 'ADJUSTMENT_OUT')),
    CONSTRAINT ck_stock_movements_quantity_positive CHECK (quantity > 0),
    CONSTRAINT ck_stock_movements_stocks_nonnegative CHECK (previous_stock >= 0 AND resulting_stock >= 0),
    CONSTRAINT ck_stock_movements_reason_nonblank CHECK (length(trim(reason)) > 0),
    CONSTRAINT ck_stock_movements_result CHECK (
        (type IN ('INITIAL_LOAD', 'ENTRY', 'ADJUSTMENT_IN') AND resulting_stock::BIGINT = previous_stock::BIGINT + quantity::BIGINT)
        OR (type = 'ADJUSTMENT_OUT' AND resulting_stock::BIGINT = previous_stock::BIGINT - quantity::BIGINT)
    ),
    CONSTRAINT ck_stock_movements_initial_zero CHECK (type <> 'INITIAL_LOAD' OR previous_stock = 0)
);
CREATE INDEX ix_stock_movements_product_id_id ON stock_movements(product_id, id);
CREATE UNIQUE INDEX uq_stock_movements_initial_load ON stock_movements(product_id) WHERE type = 'INITIAL_LOAD';
