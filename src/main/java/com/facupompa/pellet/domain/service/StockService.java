package com.facupompa.pellet.domain.service;

import com.facupompa.pellet.domain.dto.CreateStockMovementRequest;
import com.facupompa.pellet.domain.dto.ProductStockResponse;
import com.facupompa.pellet.domain.dto.StockMovementResponse;
import com.facupompa.pellet.domain.dto.StockMovementPageResponse;
import com.facupompa.pellet.domain.exception.InvalidPaginationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import java.util.ArrayList;
import java.util.List;
import com.facupompa.pellet.domain.exception.InitialStockAlreadyRecordedException;
import com.facupompa.pellet.domain.exception.ProductInactiveException;
import com.facupompa.pellet.domain.exception.ProductNotFoundException;
import com.facupompa.pellet.domain.model.StockMovementType;
import com.facupompa.pellet.persistence.entity.ProductEntity;
import com.facupompa.pellet.persistence.entity.SaleEntity;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import com.facupompa.pellet.persistence.entity.StockMovementEntity;
import com.facupompa.pellet.persistence.repository.ProductRepository;
import com.facupompa.pellet.persistence.repository.StockMovementRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class StockService {
    private final ProductRepository productRepository;
    private final StockMovementRepository stockMovementRepository;

    public StockService(ProductRepository productRepository, StockMovementRepository stockMovementRepository) {
        this.productRepository = productRepository;
        this.stockMovementRepository = stockMovementRepository;
    }

    @Transactional
    public StockMovementResponse registerMovement(Long productId, CreateStockMovementRequest request, String username) {
        if (request.type() == StockMovementType.SALE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "SALE requiere registrar una venta");
        }
        ProductEntity product = productRepository.findByIdForUpdate(productId).orElseThrow(() ->
                new ProductNotFoundException(productId));
        if (!product.isActive()) {
            throw new ProductInactiveException(productId);
        }

        if (request.type() == StockMovementType.INITIAL_LOAD && stockMovementRepository.existsByProductId(productId)) {
            throw new InitialStockAlreadyRecordedException(productId);
        }

        int quantity = request.quantity().intValueExact();
        int previousStock = product.getStockQuantity();

        product.applyStockMovement(request.type(), quantity);
        StockMovementEntity movement = new StockMovementEntity(product, request.type(), quantity, request.reason(), Instant.now(), username, previousStock, product.getStockQuantity());
        StockMovementEntity saved = stockMovementRepository.save(movement);

        return toResponse(saved);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordSaleMovement(ProductEntity lockedProduct, int quantity, SaleEntity sale) {
        int previousStock = lockedProduct.getStockQuantity();
        lockedProduct.applyStockMovement(StockMovementType.SALE, quantity);
        stockMovementRepository.save(StockMovementEntity.forSale(lockedProduct, quantity, sale, previousStock));
    }

    @Transactional(readOnly = true)
    public ProductStockResponse findProductStock(Long productId) {
        ProductEntity product = productRepository.findById(productId).orElseThrow(() ->
                new ProductNotFoundException(productId));
        return new ProductStockResponse(productId, product.getStockQuantity());
    }
    @Transactional(readOnly = true)
    public StockMovementPageResponse findMovementsByProductId(Long productId, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new InvalidPaginationException();
        }
        productRepository.findById(productId).orElseThrow(() -> new ProductNotFoundException(productId));
        // JPA admite desplazamientos int; una página extrema vacía no necesita consultarlos.
        if ((long) page * size > Integer.MAX_VALUE) {
            long total = stockMovementRepository.countByProductId(productId);
            if ((long) page * size < total) {
                throw new InvalidPaginationException();
            }
            int totalPages = (int) Math.min(Integer.MAX_VALUE, total / size + (total % size == 0 ? 0 : 1));
            return new StockMovementPageResponse(List.of(), page, size, total, totalPages, true);
        }
        Page<StockMovementEntity> movements = stockMovementRepository.findAllByProductId(productId,
                PageRequest.of(page, size, Sort.by("id")));
        List<StockMovementResponse> responses = new ArrayList<>();
        for (StockMovementEntity movement : movements) {
            responses.add(toResponse(movement));
        }
        return new StockMovementPageResponse(responses, movements.getNumber(), movements.getSize(),
                movements.getTotalElements(), movements.getTotalPages(), movements.isLast());
    }

    private StockMovementResponse toResponse(StockMovementEntity movement) {
        return new StockMovementResponse(movement.getId(), movement.getProduct().getId(), movement.getType(),
                movement.getQuantity(), movement.getReason(), movement.getRegisteredAt(), movement.getRegisteredBy(),
                movement.getPreviousStock(), movement.getResultingStock(),
                movement.getSale() == null ? null : movement.getSale().getId());
    }

}
