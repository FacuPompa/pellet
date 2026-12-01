package com.facupompa.pellet.domain.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record UpdateProductRequest(
        @NotBlank @Size(max = 255) String name,
        @NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal price,
        @NotNull Boolean active
) {
}
