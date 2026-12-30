package com.facupompa.pellet.web.controller;

import com.facupompa.pellet.domain.dto.*;
import com.facupompa.pellet.domain.service.PaymentService;
import com.facupompa.pellet.web.security.CurrentUserService;
import com.facupompa.pellet.web.exception.ApiError;
import jakarta.validation.Valid;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/payments")
public class PaymentController{

    private final PaymentService paymentService;
    private final CurrentUserService currentUserService;

    public PaymentController(PaymentService paymentService, CurrentUserService currentUserService) {
        this.paymentService = paymentService;
        this.currentUserService = currentUserService;
    }

    @PostMapping
    ResponseEntity<PaymentResponse> registerPayment(@Valid @RequestBody CreatePaymentRequest request,
                                                     @RequestHeader("Idempotency-Key") String key) {
        if (!key.matches("[a-fA-F0-9]{8}(-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}")) {
            return ResponseEntity.badRequest().build();
        }
        PaymentResponse paymentResponse = paymentService.registerPayment(
                request, currentUserService.getUsername(), UUID.fromString(key));

        return new ResponseEntity<>(paymentResponse, HttpStatus.CREATED);
    }

    @PostMapping("/{paymentId}/cancel")
    ResponseEntity<CancelPaymentResponse> cancelPayment (@PathVariable Long paymentId, @Valid @RequestBody CancelPaymentRequest request) {
        CancelPaymentResponse cancelPaymentResponse = paymentService.cancelPayment(paymentId, request, currentUserService.getUsername());

        return new ResponseEntity<>(cancelPaymentResponse, HttpStatus.OK);
    }

    @ExceptionHandler(PessimisticLockingFailureException.class)
    ResponseEntity<ApiError> handlePaymentConflict(PessimisticLockingFailureException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiError("payment-update-conflict", "Conflicto al modificar la deuda. Consultá el saldo y el historial."));
    }

    @GetMapping("/debt/{debtId}/history")
    ResponseEntity<List<PaymentHistoryResponse>> findPaymentHistoryByDebtId (@PathVariable Long debtId) {
        List<PaymentHistoryResponse> history = paymentService.findPaymentHistoryByDebtId(debtId);

        return new ResponseEntity<>(history, HttpStatus.OK);
    }
}
