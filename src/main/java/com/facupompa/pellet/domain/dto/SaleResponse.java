package com.facupompa.pellet.domain.dto;

import com.facupompa.pellet.domain.model.PaymentMethod;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record SaleResponse(Long id, PaymentMethod paymentMethod, BigDecimal total, Instant registeredAt, String registeredBy, List<Item> items) {
    public record Item(Long productId, String productCode, String productName, int quantity, BigDecimal unitPrice, BigDecimal subtotal) {
    }
}
