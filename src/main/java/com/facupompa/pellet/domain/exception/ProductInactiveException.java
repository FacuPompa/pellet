package com.facupompa.pellet.domain.exception;

public class ProductInactiveException extends RuntimeException {
    public ProductInactiveException(Long productId) {
        super("El producto con el id " + productId + " está inactivo");
    }
}
