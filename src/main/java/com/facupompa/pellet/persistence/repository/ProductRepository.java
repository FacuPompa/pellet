package com.facupompa.pellet.persistence.repository;

import com.facupompa.pellet.persistence.entity.ProductEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductRepository extends JpaRepository<ProductEntity, Long> {
    boolean existsByCode(String code);
}
