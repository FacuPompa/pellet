package com.facupompa.pellet.domain.service;

import com.facupompa.pellet.domain.dto.CreateStockMovementRequest;
import com.facupompa.pellet.domain.dto.ProductStockResponse;
import com.facupompa.pellet.domain.dto.StockMovementResponse;
import com.facupompa.pellet.domain.exception.InitialStockAlreadyRecordedException;
import com.facupompa.pellet.domain.exception.ProductInactiveException;
import com.facupompa.pellet.domain.exception.ProductNotFoundException;
import com.facupompa.pellet.domain.model.StockMovementType;
import com.facupompa.pellet.persistence.entity.ProductEntity;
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

        return new StockMovementResponse(saved.getId(), productId, saved.getType(), saved.getQuantity(), saved.getReason(), saved.getRegisteredAt(), saved.getRegisteredBy(), saved.getPreviousStock(), saved.getResultingStock());
    }

    @Transactional(readOnly = true)
    public ProductStockResponse findProductStock(Long productId) {
        ProductEntity product = productRepository.findById(productId).orElseThrow(() ->
                new ProductNotFoundException(productId));
        return new ProductStockResponse(productId, product.getStockQuantity());
    }
}
