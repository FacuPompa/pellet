package com.facupompa.pellet.domain.service;

import com.facupompa.pellet.domain.dto.CreateSaleRequest;
import com.facupompa.pellet.domain.dto.SaleResponse;
import com.facupompa.pellet.domain.exception.ProductNotFoundException;
import com.facupompa.pellet.persistence.entity.ProductEntity;
import com.facupompa.pellet.persistence.entity.SaleEntity;
import com.facupompa.pellet.persistence.repository.ProductRepository;
import com.facupompa.pellet.persistence.repository.SaleRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

@Service
public class SaleService {
    private final ProductRepository products;
    private final SaleRepository sales;
    private final StockService stock;

    public SaleService(ProductRepository products, SaleRepository sales, StockService stock) {
        this.products = products;
        this.sales = sales;
        this.stock = stock;
    }

    @Transactional
    public SaleResponse registerSale(CreateSaleRequest request, String username) {
        Map<Long, Integer> quantities = new TreeMap<>();
        for (CreateSaleRequest.Item item : request.items()) {
            if (quantities.putIfAbsent(item.productId(), item.quantity().intValueExact()) != null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Repetiste un producto en la venta");
            }
        }

        SaleEntity sale = new SaleEntity(request.paymentMethod(), Instant.now(), username);
        Map<ProductEntity, Integer> lockedProducts = new LinkedHashMap<>();
        for (var entry : quantities.entrySet()) {
            Long productId = entry.getKey();
            ProductEntity product = products.findByIdForUpdate(productId)
                    .orElseThrow(() -> new ProductNotFoundException(productId));
            lockedProducts.put(product, entry.getValue());
            sale.addItem(product, entry.getValue());
        }

        SaleEntity saved = sales.save(sale);
        lockedProducts.forEach((product, quantity) -> stock.recordSaleMovement(product, quantity, saved));
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public SaleResponse findSale(Long saleId) {
        return sales.findById(saleId).map(this::toResponse)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Venta no encontrada"));
    }

    private SaleResponse toResponse(SaleEntity sale) {
        var items = sale.getItems().stream()
                .map(item -> new SaleResponse.Item(item.getProductId(), item.getProductCode(), item.getProductName(),
                        item.getQuantity(), item.getUnitPrice(), item.getSubtotal()))
                .toList();
        return new SaleResponse(sale.getId(), sale.getPaymentMethod(), sale.getTotal(),
                sale.getRegisteredAt(), sale.getRegisteredBy(), items);
    }
}
