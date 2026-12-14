package com.facupompa.pellet.domain.dto;

import com.facupompa.pellet.domain.model.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;

public record CreateSaleRequest(
        @NotNull PaymentMethod paymentMethod,
        @NotEmpty @Size(max = 100) List<@NotNull @Valid Item> items
) {
    public record Item(@NotNull @Positive Long productId,
                       @NotNull @Positive @Digits(integer = 10, fraction = 0)
                       @DecimalMax("2147483647") BigDecimal quantity) {
    }
}
