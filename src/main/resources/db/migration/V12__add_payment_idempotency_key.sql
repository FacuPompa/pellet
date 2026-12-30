-- Los cobros previos a V12 no recibieron clave del cliente.
ALTER TABLE payments
    ADD COLUMN idempotency_key UUID,
    ADD CONSTRAINT uq_payments_idempotency_key UNIQUE (idempotency_key);
