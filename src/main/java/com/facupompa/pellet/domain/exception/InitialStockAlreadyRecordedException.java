package com.facupompa.pellet.domain.exception;

public class InitialStockAlreadyRecordedException extends RuntimeException {
    public InitialStockAlreadyRecordedException(Long productId) {
        super("El producto ya tiene movimientos y no admite una carga inicial. Id: " + productId);
    }
}
