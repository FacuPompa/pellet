package com.facupompa.pellet.domain.exception;

public class SaleKeyConflictException extends RuntimeException {
    public SaleKeyConflictException() {
        super("La clave de idempotencia ya se usó para otra venta");
    }
}
