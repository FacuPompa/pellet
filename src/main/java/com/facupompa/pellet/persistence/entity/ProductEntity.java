package com.facupompa.pellet.persistence.entity;

import com.facupompa.pellet.domain.exception.InsufficientStockException;
import com.facupompa.pellet.domain.exception.ProductInactiveException;
import com.facupompa.pellet.domain.exception.StockLimitExceededException;
import com.facupompa.pellet.domain.model.StockMovementType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "products", uniqueConstraints = @UniqueConstraint(name = "uq_products_code", columnNames = "code"))
@Getter
@NoArgsConstructor
public class ProductEntity {

    @Id
    @Column(name = "id")
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "code", nullable = false, length = 50, updatable = false)
    private String code;

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Column(name = "price", nullable = false, precision = 19, scale = 2)
    private BigDecimal price;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "stock_quantity", nullable = false)
    private Integer stockQuantity;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", nullable = false, length = 100, updatable = false)
    private String createdBy;
    public ProductEntity(String code, String name, BigDecimal price, Instant createdAt, String createdBy) {
        this.code = code;
        this.name = name;
        this.price = price;
        this.active = true;
        this.stockQuantity = 0;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
    }

    public void updateDetails(String name, BigDecimal price, boolean active) {
        this.name = name;
        this.price = price;
        this.active = active;
    }

    public void applyStockMovement(StockMovementType type, int quantity) {
        if (!active) {
            throw new ProductInactiveException(id);
        }
        if (type == null || quantity <= 0) {
            throw new IllegalArgumentException("El tipo es obligatorio y la cantidad debe ser positiva");
        }
        long resultingStock = switch (type) {
            case INITIAL_LOAD, ENTRY, ADJUSTMENT_IN -> (long) stockQuantity + quantity;
            case ADJUSTMENT_OUT, SALE -> (long) stockQuantity - quantity;
        };
        if (resultingStock < 0) {
            throw new InsufficientStockException(id);
        }
        if (resultingStock > Integer.MAX_VALUE) {
            throw new StockLimitExceededException(id);
        }
        stockQuantity = (int) resultingStock;
    }
}
