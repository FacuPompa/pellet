package com.facupompa.pellet.domain.service;

import com.facupompa.pellet.domain.dto.*;
import com.facupompa.pellet.domain.exception.DebtNotFoundException;
import com.facupompa.pellet.domain.exception.PaymentExceedsBalanceException;
import com.facupompa.pellet.domain.exception.PaymentKeyConflictException;
import com.facupompa.pellet.domain.exception.PaymentNotFoundException;
import com.facupompa.pellet.persistence.entity.DebtEntity;
import com.facupompa.pellet.persistence.entity.PaymentEntity;
import com.facupompa.pellet.persistence.repository.DebtRepository;
import com.facupompa.pellet.persistence.repository.PaymentRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class PaymentService {

    private final DebtRepository debtRepository;
    private final PaymentRepository paymentRepository;

    public PaymentService(DebtRepository debtRepository, PaymentRepository paymentRepository) {
        this.debtRepository = debtRepository;
        this.paymentRepository = paymentRepository;
    }

    @Transactional
    public PaymentResponse registerPayment(CreatePaymentRequest request, String registeredBy, UUID key) {
        DebtEntity debt = lockDebt(request.debtId());

        // El reintento debe devolver el alta original incluso si ya se saldó la deuda.
        var previous = paymentRepository.findByIdempotencyKey(key);
        if (previous.isPresent()) {
            PaymentEntity payment = previous.get();
            if (!registeredBy.equals(payment.getRegisteredBy())
                    || !request.debtId().equals(payment.getDebt().getId())
                    || request.amount().compareTo(payment.getAmount()) != 0
                    || request.paymentMethod() != payment.getPaymentMethod()) {
                throw new PaymentKeyConflictException();
            }
            return toResponse(payment);
        }

        List<PaymentEntity> payments = paymentRepository.findAllByDebtId(debt.getId());
        BigDecimal totalPaid = BigDecimal.ZERO;

        for (PaymentEntity payment : payments) {
            if(!payment.isCancelled()) {
                totalPaid = totalPaid.add(payment.getAmount());
            }
        }

        BigDecimal remainingBalance = debt.getOriginalAmount().subtract(totalPaid);

        if (request.amount().compareTo(remainingBalance) > 0) {
            throw new PaymentExceedsBalanceException();
        }
        PaymentEntity payment = new PaymentEntity(
                debt, request.amount().setScale(2), Instant.now().truncatedTo(ChronoUnit.MICROS),
                request.paymentMethod(), registeredBy, key
        );

        return toResponse(paymentRepository.save(payment));
    }

    private PaymentResponse toResponse(PaymentEntity payment) {
        return new PaymentResponse(payment.getId(), payment.getDebt().getId(), payment.getAmount(),
                payment.getPaymentMethod(), payment.getRegisteredAt(), payment.getRegisteredBy());
    }

    @Transactional
    public CancelPaymentResponse cancelPayment(Long paymentId, CancelPaymentRequest request, String cancelledBy) {
        // Leer solo el ID evita cargar una versión del cobro anterior a la espera del bloqueo.
        Long debtId = paymentRepository.findDebtIdByPaymentId(paymentId)
                .orElseThrow(() -> new PaymentNotFoundException(paymentId));
        lockDebt(debtId);
        PaymentEntity payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new PaymentNotFoundException(paymentId));

        payment.cancel(request.reason(), Instant.now(), cancelledBy);

        return new CancelPaymentResponse(
                payment.getId(),
                payment.getDebt().getId(),
                payment.getAmount(),
                payment.getCancelledAt(),
                payment.getCancellationReason(),
                payment.getCancelledBy()
        );
    }

    private DebtEntity lockDebt(Long debtId) {
        return debtRepository.findByIdForUpdate(debtId)
                .orElseThrow(() -> new DebtNotFoundException(debtId));
    }

    @Transactional(readOnly = true)
    public List<PaymentHistoryResponse> findPaymentHistoryByDebtId(Long debtId){
        DebtEntity debt = debtRepository.findById(debtId).orElseThrow(() -> {
            return new DebtNotFoundException(debtId);
        });

        List<PaymentEntity> payments = paymentRepository.findAllByDebtIdOrderByRegisteredAtAscIdAsc(debt.getId());

        List<PaymentHistoryResponse> responses = new ArrayList<>();

        for (PaymentEntity payment : payments) {
            PaymentHistoryResponse response = new PaymentHistoryResponse(
                    payment.getId(),
                    payment.getDebt().getId(),
                    payment.getAmount(),
                    payment.getPaymentMethod(),
                    payment.getRegisteredAt(),
                    payment.getCancelledAt(),
                    payment.getCancellationReason(),
                    payment.getRegisteredBy(),
                    payment.getCancelledBy()
            );
            responses.add(response);
        }
        return responses;
    }
}
