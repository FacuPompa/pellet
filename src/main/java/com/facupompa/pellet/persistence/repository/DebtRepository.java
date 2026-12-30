package com.facupompa.pellet.persistence.repository;

import com.facupompa.pellet.persistence.entity.DebtEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DebtRepository extends JpaRepository<DebtEntity, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from DebtEntity d where d.id = :debtId")
    Optional<DebtEntity> findByIdForUpdate(@Param("debtId") Long debtId);

    List<DebtEntity> findAllByCustomerId(Long customerId);
    Page<DebtEntity> findAllByCustomerId(Long customerId, Pageable pageable);
}
