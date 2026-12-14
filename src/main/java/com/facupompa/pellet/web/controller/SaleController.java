package com.facupompa.pellet.web.controller;

import com.facupompa.pellet.domain.dto.CreateSaleRequest;
import com.facupompa.pellet.domain.dto.SaleResponse;
import com.facupompa.pellet.domain.service.SaleService;
import com.facupompa.pellet.web.security.CurrentUserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/sales")
public class SaleController {
    private final SaleService sales;
    private final CurrentUserService currentUser;

    public SaleController(SaleService sales, CurrentUserService currentUser) {
        this.sales = sales;
        this.currentUser = currentUser;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    SaleResponse registerSale(@Valid @RequestBody CreateSaleRequest request) {
        return sales.registerSale(request, currentUser.getUsername());
    }

    @GetMapping("/{saleId}")
    SaleResponse findSale(@PathVariable Long saleId) {
        return sales.findSale(saleId);
    }
}
