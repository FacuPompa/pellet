-- Las ventas históricas no tienen clave. NULL distingue el vencimiento automático del explícito.
ALTER TABLE sales
    ADD COLUMN idempotency_key UUID,
    ADD COLUMN requested_due_date DATE,
    ADD CONSTRAINT uq_sales_idempotency_key UNIQUE (idempotency_key);
