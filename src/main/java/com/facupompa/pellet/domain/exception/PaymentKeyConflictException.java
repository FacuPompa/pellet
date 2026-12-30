package com.facupompa.pellet.domain.exception;

public class PaymentKeyConflictException extends RuntimeException {
    public PaymentKeyConflictException() {
        super("La clave de idempotencia ya se usó para otro cobro");
    }
}
