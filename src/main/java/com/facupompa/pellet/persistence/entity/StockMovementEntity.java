package com.facupompa.pellet.persistence.entity;

import com.facupompa.pellet.domain.model.StockMovementType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "stock_movements")
@Getter
@NoArgsConstructor
public class StockMovementEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, updatable = false)
    private ProductEntity product;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30, updatable = false)
    private StockMovementType type;

    @Column(nullable = false, updatable = false)
    private Integer quantity;

    @Column(nullable = false, length = 255, updatable = false)
    private String reason;

    @Column(name = "registered_at", nullable = false, updatable = false)
    private Instant registeredAt;

    @Column(name = "registered_by", nullable = false, length = 100, updatable = false)
    private String registeredBy;

    @Column(name = "previous_stock", nullable = false, updatable = false)
    private Integer previousStock;

    @Column(name = "resulting_stock", nullable = false, updatable = false)
    private Integer resultingStock;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sale_id", updatable = false)
    private SaleEntity sale;

    public static StockMovementEntity forSale(ProductEntity product, int quantity, SaleEntity sale,
                                              int previousStock) {
        StockMovementEntity movement = new StockMovementEntity(product, StockMovementType.SALE, quantity,
                sale.getDebt() == null ? "Venta al contado" : "Venta a cuenta", sale.getRegisteredAt(), sale.getRegisteredBy(), previousStock,
                product.getStockQuantity());
        movement.sale = sale;
        return movement;
    }

    public StockMovementEntity(ProductEntity product, StockMovementType type, Integer quantity, String reason, Instant registeredAt, String registeredBy, Integer previousStock, Integer resultingStock) {
        this.product = product;
        this.type = type;
        this.quantity = quantity;
        this.reason = reason;
        this.registeredAt = registeredAt;
        this.registeredBy = registeredBy;
        this.previousStock = previousStock;
        this.resultingStock = resultingStock;
    }
}
