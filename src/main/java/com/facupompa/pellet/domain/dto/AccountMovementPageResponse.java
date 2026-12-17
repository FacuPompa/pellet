package com.facupompa.pellet.domain.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record AccountMovementPageResponse(List<Movement> content, int page, int size,
                                          long totalElements, long totalPages, boolean last) {
    public enum Type { CHARGE, PAYMENT, PAYMENT_CANCELLATION }

    public record Movement(Type type, Instant occurredAt, BigDecimal amount, Long debtId,
                           Long saleId, Long paymentId, String description, String username) {
    }
}
