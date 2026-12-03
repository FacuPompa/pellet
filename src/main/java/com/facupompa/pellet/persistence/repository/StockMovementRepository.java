package com.facupompa.pellet.persistence.repository;

import com.facupompa.pellet.persistence.entity.StockMovementEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockMovementRepository extends JpaRepository<StockMovementEntity, Long> {
    boolean existsByProductId(Long productId);
}
