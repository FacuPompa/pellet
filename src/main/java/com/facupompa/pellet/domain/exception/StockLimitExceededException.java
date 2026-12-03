package com.facupompa.pellet.domain.exception;

public class StockLimitExceededException extends RuntimeException {
    public StockLimitExceededException(Long productId) {
        super("Se supera el límite de existencias del producto con el id " + productId);
    }
}
