package com.facupompa.pellet.persistence.repository;

import com.facupompa.pellet.persistence.entity.SaleEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SaleRepository extends JpaRepository<SaleEntity, Long> {
}
