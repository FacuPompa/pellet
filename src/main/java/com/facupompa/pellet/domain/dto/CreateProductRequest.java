package com.facupompa.pellet.domain.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record CreateProductRequest(
        @NotBlank @Size(max = 50) String code,
        @NotBlank @Size(max = 255) String name,
        @NotNull @Positive @Digits(integer = 17, fraction = 2) BigDecimal price
        ) {
}
