package com.facupompa.pellet.domain.dto;

import com.facupompa.pellet.domain.model.StockMovementType;
import java.time.Instant;

public record StockMovementResponse(
        Long id,
        Long productId,
        StockMovementType type,
        Integer quantity,
        String reason,
        Instant registeredAt,
        String registeredBy,
        Integer previousStock,
        Integer resultingStock,
        Long saleId
) {
}
