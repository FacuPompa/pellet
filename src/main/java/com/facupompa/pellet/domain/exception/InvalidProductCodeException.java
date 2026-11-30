package com.facupompa.pellet.domain.exception;

public class InvalidProductCodeException extends RuntimeException {
    public InvalidProductCodeException() {
        super("El código normalizado debe contener entre 1 y 50 caracteres");
    }
}
