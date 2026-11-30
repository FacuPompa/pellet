package com.facupompa.pellet.domain.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record ProductResponse(
        Long id,
        String code,
        String name,
        BigDecimal price,
        boolean active,
        Integer stockQuantity,
        Instant createdAt,
        String createdBy
) {
}
