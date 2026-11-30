package com.facupompa.pellet.domain.exception;

public class ProductNotFoundException extends RuntimeException {
    public ProductNotFoundException(Long productId) {
        super("Producto con el id: " + productId + " no encontrado");
    }
}
