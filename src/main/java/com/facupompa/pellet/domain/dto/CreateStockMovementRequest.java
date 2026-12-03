package com.facupompa.pellet.domain.dto;

import com.facupompa.pellet.domain.model.StockMovementType;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record CreateStockMovementRequest(
        @NotNull StockMovementType type,
        @NotNull @Positive @Digits(integer = 10, fraction = 0) @DecimalMax("2147483647") BigDecimal quantity,
        @NotBlank @Size(max = 255) String reason
) {
}
