package com.facupompa.pellet.domain.exception;

public class ProductCodeAlreadyExistsException extends RuntimeException {
    public ProductCodeAlreadyExistsException(String code) {
        super("Ya existe un producto con el código: " + code);
    }
}
