package com.facupompa.pellet.domain.service;

import com.facupompa.pellet.domain.dto.CreateSaleRequest;
import com.facupompa.pellet.domain.dto.CustomerSalePageResponse;
import com.facupompa.pellet.domain.exception.CustomerNotFoundException;
import com.facupompa.pellet.domain.exception.InvalidPaginationException;
import com.facupompa.pellet.persistence.repository.CustomerRepository;
import org.springframework.data.domain.PageRequest;
import java.util.List;
import com.facupompa.pellet.domain.dto.CreateDebtRequest;
import com.facupompa.pellet.persistence.repository.DebtRepository;
import java.math.BigDecimal;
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

    private static final BigDecimal MAX_DEBT_AMOUNT = new BigDecimal("99999999999999999.99");

    private final DebtService debtService;
    private final DebtRepository debts;
    private final CustomerRepository customers;

    public SaleService(ProductRepository products, SaleRepository sales, StockService stock,
                       DebtService debtService, DebtRepository debts, CustomerRepository customers) {
        this.customers = customers;
        this.debtService = debtService;
        this.debts = debts;
        this.products = products;
        this.sales = sales;
        this.stock = stock;
    }

    @Transactional
    public SaleResponse registerSale(CreateSaleRequest request, String username) {
        boolean onAccount = request.customerId() != null;
        if (onAccount == (request.paymentMethod() != null) || (!onAccount && request.dueDate() != null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Indicá un medio de pago para contado o un cliente para venta a cuenta");
        }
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

        if (onAccount) {
            if (sale.getTotal().compareTo(MAX_DEBT_AMOUNT) > 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El total supera el importe máximo de una deuda");
            }
            var debt = debtService.registerDebt(new CreateDebtRequest(
                    request.customerId(), "Venta a cuenta", sale.getTotal(), request.dueDate()));
            sale.linkDebt(debts.getReferenceById(debt.id()));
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

    @Transactional(readOnly = true)
    public CustomerSalePageResponse findSalesByCustomerId(Long customerId, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new InvalidPaginationException();
        }
        if (!customers.existsById(customerId)) {
            throw new CustomerNotFoundException(customerId);
        }
        long offset = (long) page * size;
        if (offset > Integer.MAX_VALUE) {
            long total = sales.countByCustomerId(customerId);
            if (offset < total) {
                throw new InvalidPaginationException();
            }
            int totalPages = (int) Math.min(Integer.MAX_VALUE, Math.ceilDiv(total, size));
            return new CustomerSalePageResponse(List.of(), page, size, total, totalPages, true);
        }

        var result = sales.findByCustomerId(customerId, PageRequest.of(page, size));
        var content = result.getContent().stream()
                .map(sale -> new CustomerSalePageResponse.Item(sale.getId(), sale.getRegisteredAt(),
                        sale.getTotal(), sale.getDebtId(), sale.getDueDate()))
                .toList();
        return new CustomerSalePageResponse(content, result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages(), result.isLast());
    }

    private SaleResponse toResponse(SaleEntity sale) {
        var items = sale.getItems().stream()
                .map(item -> new SaleResponse.Item(item.getProductId(), item.getProductCode(), item.getProductName(),
                        item.getQuantity(), item.getUnitPrice(), item.getSubtotal()))
                .toList();
        var debt = sale.getDebt();
        return new SaleResponse(sale.getId(), sale.getPaymentMethod(), sale.getTotal(),
                sale.getRegisteredAt(), sale.getRegisteredBy(), items,
                debt == null ? null : debt.getCustomer().getId(),
                debt == null ? null : debt.getId(),
                debt == null ? null : debt.getDueDate());
    }
}
