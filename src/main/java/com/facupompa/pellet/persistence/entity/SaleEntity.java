package com.facupompa.pellet.persistence.entity;

import com.facupompa.pellet.domain.model.PaymentMethod;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "sales")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SaleEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    @Column(name = "requested_due_date", updatable = false)
    private LocalDate requestedDueDate;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private PaymentMethod paymentMethod;

    @Column(nullable = false, precision = 32, scale = 2)
    private BigDecimal total;

    @Column(nullable = false)
    private Instant registeredAt;

    @Column(nullable = false, length = 100)
    private String registeredBy;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "debt_id", unique = true, updatable = false)
    private DebtEntity debt;

    public void linkDebt(DebtEntity debt) {
        this.debt = debt;
    }

    @OneToMany(mappedBy = "sale", cascade = CascadeType.PERSIST)
    @OrderBy("id ASC")
    private List<SaleItemEntity> items = new ArrayList<>();

    public SaleEntity(PaymentMethod paymentMethod, Instant registeredAt, String registeredBy,
                      UUID idempotencyKey, LocalDate requestedDueDate) {
        this.idempotencyKey = Objects.requireNonNull(idempotencyKey);
        this.requestedDueDate = requestedDueDate;
        this.paymentMethod = paymentMethod;
        this.registeredAt = registeredAt;
        this.registeredBy = registeredBy;
        this.total = BigDecimal.ZERO;
    }

    public void addItem(ProductEntity product, int quantity) {
        SaleItemEntity item = new SaleItemEntity(this, product, quantity);
        items.add(item);
        total = total.add(item.getSubtotal());
    }
}
