package com.facupompa.pellet.domain.dto;

import com.facupompa.pellet.domain.model.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;
import java.time.LocalDate;

public record CreateSaleRequest(
        PaymentMethod paymentMethod,
        @Positive Long customerId,
        LocalDate dueDate,
        @NotEmpty @Size(max = 100) List<@NotNull @Valid Item> items
) {
    public CreateSaleRequest(PaymentMethod paymentMethod, List<Item> items) {
        this(paymentMethod, null, null, items);
    }

    public record Item(@NotNull @Positive Long productId, @NotNull @Positive @Digits(integer = 10, fraction = 0) @DecimalMax("2147483647") BigDecimal quantity) {
    }
}
