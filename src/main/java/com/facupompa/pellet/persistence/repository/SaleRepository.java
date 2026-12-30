package com.facupompa.pellet.persistence.repository;

import com.facupompa.pellet.persistence.entity.SaleEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface SaleRepository extends JpaRepository<SaleEntity, Long> {
    // Se libera al confirmar o revertir. Dos claves que compartan el bloqueo
    // se distinguen por el UUID completo en la consulta posterior.
    @Query(value = "select 1 from pg_advisory_xact_lock(hashtextextended(cast(:key as text), 0))",
            nativeQuery = true)
    int lockSaleKey(@Param("key") UUID key);

    Optional<SaleEntity> findByIdempotencyKey(UUID key);

    @Query("""
            select s.id as id, s.registeredAt as registeredAt, s.total as total,
                   d.id as debtId, d.dueDate as dueDate
            from SaleEntity s join s.debt d
            where d.customer.id = :customerId
            order by s.registeredAt desc, s.id desc
            """)
    Page<CustomerSaleSummary> findByCustomerId(@Param("customerId") Long customerId, Pageable pageable);

    @Query("select count(s) from SaleEntity s where s.debt.customer.id = :customerId")
    long countByCustomerId(@Param("customerId") Long customerId);

    interface CustomerSaleSummary {
        Long getId();
        java.time.Instant getRegisteredAt();
        java.math.BigDecimal getTotal();
        Long getDebtId();
        java.time.LocalDate getDueDate();
    }
}
