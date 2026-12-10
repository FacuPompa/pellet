package com.facupompa.pellet.web.controller;

import com.facupompa.pellet.domain.dto.CreateStockMovementRequest;
import com.facupompa.pellet.domain.dto.ProductStockResponse;
import com.facupompa.pellet.domain.dto.StockMovementResponse;
import com.facupompa.pellet.domain.dto.StockMovementPageResponse;
import com.facupompa.pellet.domain.service.StockService;
import com.facupompa.pellet.web.security.CurrentUserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/products/{productId}")
public class StockController {
    private final StockService stockService;
    private final CurrentUserService currentUserService;

    public StockController(StockService stockService, CurrentUserService currentUserService) {
        this.stockService = stockService;
        this.currentUserService = currentUserService;
    }

    @PostMapping("/stock-movements")
    ResponseEntity<StockMovementResponse> registerMovement(@PathVariable Long productId, @Valid @RequestBody CreateStockMovementRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(stockService.registerMovement(productId, request, currentUserService.getUsername()));
    }

    @GetMapping("/stock")
    ResponseEntity<ProductStockResponse> findProductStock(@PathVariable Long productId) {
        return ResponseEntity.ok(stockService.findProductStock(productId));
    }
    @GetMapping("/stock-movements")
    ResponseEntity<StockMovementPageResponse> findMovementsByProductId(
            @PathVariable Long productId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(stockService.findMovementsByProductId(productId, page, size));
    }

}
