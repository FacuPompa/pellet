package com.facupompa.pellet.web.exception;

import com.facupompa.pellet.domain.exception.*;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.security.core.AuthenticationException;

@RestControllerAdvice
public class RestExceptionHandler {

    @ExceptionHandler(CustomerNotFoundException.class)
    public ResponseEntity<ApiError> handleCustomerNotFound(CustomerNotFoundException exception) {
        ApiError error = new ApiError("customer-not-found", exception.getMessage());

        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error);
    }

    @ExceptionHandler(DebtNotFoundException.class)
    ResponseEntity<ApiError> handleDebtNotFound (DebtNotFoundException exception) {
        ApiError error = new ApiError("debt-not-found", exception.getMessage());

        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error);
    }

    @ExceptionHandler(PaymentExceedsBalanceException.class)
    ResponseEntity<ApiError> handlePaymentExceedsBalance (PaymentExceedsBalanceException exception) {
        ApiError error = new ApiError("payment-exceeds-balance", exception.getMessage());

        return ResponseEntity.status(HttpStatus.CONFLICT).body(error); // codigo 409
    }

    @ExceptionHandler(PaymentNotFoundException.class)
    ResponseEntity<ApiError> handlePaymentNotFound(PaymentNotFoundException exception) {
        ApiError error = new ApiError("payment-not-found", exception.getMessage());

        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error);
    }

    @ExceptionHandler(PaymentAlreadyCancelledException.class)
    ResponseEntity<ApiError> handlePaymentAlreadyCancelled(PaymentAlreadyCancelledException exception) {
        ApiError error = new ApiError("payment-already-cancelled", exception.getMessage());

        return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ApiError> handleAuthentication(AuthenticationException exception) {
        ApiError error = new ApiError("invalid-credentials", "Usuario o contrasenia incorrectos");

        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(error);
    }

    @ExceptionHandler(InvalidPaginationException.class)
    ResponseEntity<ApiError> handleInvalidPagination(InvalidPaginationException exception) {
        ApiError error = new ApiError("invalid-pagination", exception.getMessage());

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
    }
    @ExceptionHandler(ProductNotFoundException.class)
    ResponseEntity<ApiError> handleProductNotFound(ProductNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ApiError("product-not-found", exception.getMessage()));
    }

    @ExceptionHandler(ProductCodeAlreadyExistsException.class)
    ResponseEntity<ApiError> handleProductCodeAlreadyExists(ProductCodeAlreadyExistsException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiError("product-code-already-exists", exception.getMessage()));
    }

    @ExceptionHandler(InvalidProductCodeException.class)
    ResponseEntity<ApiError> handleInvalidProductCode(InvalidProductCodeException exception) {
        return ResponseEntity.badRequest().body(new ApiError("invalid-product-code", exception.getMessage()));
    }
    @ExceptionHandler(PaymentKeyConflictException.class)
    ResponseEntity<ApiError> handlePaymentKeyConflict(PaymentKeyConflictException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiError("idempotency-key-conflict", exception.getMessage()));
    }

    @ExceptionHandler(SaleKeyConflictException.class)
    ResponseEntity<ApiError> handleSaleKeyConflict(SaleKeyConflictException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiError("idempotency-key-conflict", exception.getMessage()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ApiError> handleDataIntegrity(DataIntegrityViolationException exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (!(cause instanceof ConstraintViolationException violation)) {
                continue;
            }
            // Dos deudas distintas no comparten bloqueo y pueden competir por la misma clave.
            if ("uq_payments_idempotency_key".equals(violation.getConstraintName())) {
                return handlePaymentKeyConflict(new PaymentKeyConflictException());
            }
            if ("uq_sales_idempotency_key".equals(violation.getConstraintName())) {
                return handleSaleKeyConflict(new SaleKeyConflictException());
            }
            if ("uq_products_code".equals(violation.getConstraintName())) {
                return ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(new ApiError("product-code-already-exists", "Ya existe un producto con ese código"));
            }
        }
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ApiError("data-integrity-error", "No se pudo guardar la información"));
    }
    @ExceptionHandler(ProductInactiveException.class)
    ResponseEntity<ApiError> handleProductInactive(ProductInactiveException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError("product-inactive", exception.getMessage()));
    }

    @ExceptionHandler(InsufficientStockException.class)
    ResponseEntity<ApiError> handleInsufficientStock(InsufficientStockException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError("insufficient-stock", exception.getMessage()));
    }

    @ExceptionHandler(InitialStockAlreadyRecordedException.class)
    ResponseEntity<ApiError> handleInitialStockAlreadyRecorded(InitialStockAlreadyRecordedException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError("initial-stock-already-recorded", exception.getMessage()));
    }

    @ExceptionHandler(StockLimitExceededException.class)
    ResponseEntity<ApiError> handleStockLimitExceeded(StockLimitExceededException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError("stock-limit-exceeded", exception.getMessage()));
    }

    @ExceptionHandler(PessimisticLockingFailureException.class)
    ResponseEntity<ApiError> handleConcurrentProductUpdate(PessimisticLockingFailureException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiError("product-update-conflict", "No se pudo completar la modificación concurrente. Consultá el estado actual"));
    }

}
