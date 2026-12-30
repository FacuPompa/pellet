package com.facupompa.pellet.persistence.repository;

import com.facupompa.pellet.persistence.entity.PaymentEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<PaymentEntity, Long> {
    Optional<PaymentEntity> findByIdempotencyKey(UUID idempotencyKey);

    @Query("select p.debt.id from PaymentEntity p where p.id = :paymentId")
    Optional<Long> findDebtIdByPaymentId(@Param("paymentId") Long paymentId);

    List<PaymentEntity> findAllByDebtId(Long debtId);
    List<PaymentEntity> findAllByDebtIdOrderByRegisteredAtAscIdAsc(Long debtId);
}
