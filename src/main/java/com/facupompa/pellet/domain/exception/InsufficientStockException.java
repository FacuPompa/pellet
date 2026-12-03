package com.facupompa.pellet.domain.exception;

public class InsufficientStockException extends RuntimeException {
    public InsufficientStockException(Long productId) {
        super("Stock insuficiente para el producto con el id " + productId);
    }
}
