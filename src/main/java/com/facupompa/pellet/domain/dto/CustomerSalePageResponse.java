package com.facupompa.pellet.domain.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record CustomerSalePageResponse(List<Item> content, int page, int size,
                                       long totalElements, int totalPages, boolean last) {
    public record Item(Long id, Instant registeredAt, BigDecimal total, Long debtId, LocalDate dueDate) {
    }
}
