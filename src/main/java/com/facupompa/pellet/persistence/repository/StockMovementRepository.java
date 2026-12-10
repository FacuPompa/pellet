package com.facupompa.pellet.persistence.repository;

import com.facupompa.pellet.persistence.entity.StockMovementEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface StockMovementRepository extends JpaRepository<StockMovementEntity, Long> {
    boolean existsByProductId(Long productId);
    Page<StockMovementEntity> findAllByProductId(Long productId, Pageable pageable);
    long countByProductId(Long productId);
}
