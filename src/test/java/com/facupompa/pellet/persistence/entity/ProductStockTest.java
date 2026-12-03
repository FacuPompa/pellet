package com.facupompa.pellet.persistence.entity;

import com.facupompa.pellet.domain.exception.*;
import com.facupompa.pellet.domain.model.StockMovementType;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;

class ProductStockTest {
    private ProductEntity product() {
        return new ProductEntity("TEST", "Producto", BigDecimal.TEN, Instant.parse("2026-12-03T12:00:00Z"), "admin");
    }
    @Test
    void additionsAndCompensatingAdjustmentPreserveProductData() {
        ProductEntity p = product();
        p.applyStockMovement(StockMovementType.INITIAL_LOAD, 10);
        p.applyStockMovement(StockMovementType.ENTRY, 5);
        p.applyStockMovement(StockMovementType.ADJUSTMENT_OUT, 2);
        assertEquals(13, p.getStockQuantity());
        p.applyStockMovement(StockMovementType.ADJUSTMENT_IN, 2);
        assertEquals(15, p.getStockQuantity());
        assertEquals("TEST", p.getCode());
        assertEquals("Producto", p.getName());
        assertEquals(BigDecimal.TEN, p.getPrice());
        assertEquals("admin", p.getCreatedBy());
    }
    @Test
    void exactWithdrawalLeavesZeroAndExcessDoesNotChangeStock() {
        ProductEntity p = product();
        p.applyStockMovement(StockMovementType.ENTRY, 5);
        assertThrows(InsufficientStockException.class, () -> p.applyStockMovement(StockMovementType.ADJUSTMENT_OUT, 6));
        assertEquals(5, p.getStockQuantity());
        p.applyStockMovement(StockMovementType.ADJUSTMENT_OUT, 5);
        assertEquals(0, p.getStockQuantity());
    }
    @Test
    void rejectsOverflowWithoutWrappingOrChangingStock() {
        ProductEntity p = product();
        p.applyStockMovement(StockMovementType.ENTRY, Integer.MAX_VALUE);
        assertThrows(StockLimitExceededException.class, () -> p.applyStockMovement(StockMovementType.ENTRY, 1));
        assertEquals(Integer.MAX_VALUE, p.getStockQuantity());
    }
    @Test
    void rejectsInactiveAndInvalidArguments() {
        ProductEntity p = product();
        assertThrows(IllegalArgumentException.class, () -> p.applyStockMovement(StockMovementType.ENTRY, 0));
        assertThrows(IllegalArgumentException.class, () -> p.applyStockMovement(StockMovementType.ENTRY, -1));
        assertThrows(IllegalArgumentException.class, () -> p.applyStockMovement(null, 1));
        p.updateDetails("Producto", BigDecimal.TEN, false);
        assertThrows(ProductInactiveException.class, () -> p.applyStockMovement(StockMovementType.ENTRY, 1));
        assertEquals(0, p.getStockQuantity());
    }
}
