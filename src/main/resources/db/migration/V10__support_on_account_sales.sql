ALTER TABLE sales
    ALTER COLUMN payment_method DROP NOT NULL,
    ADD COLUMN debt_id BIGINT REFERENCES debts(id),
    ADD CONSTRAINT uq_sales_debt UNIQUE (debt_id),
    ADD CONSTRAINT ck_sales_payment_or_debt CHECK ((payment_method IS NULL) <> (debt_id IS NULL));
