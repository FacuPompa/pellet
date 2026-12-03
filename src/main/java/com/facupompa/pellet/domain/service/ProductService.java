package com.facupompa.pellet.domain.service;

import com.facupompa.pellet.domain.dto.*;
import com.facupompa.pellet.domain.exception.*;
import com.facupompa.pellet.persistence.entity.ProductEntity;
import com.facupompa.pellet.persistence.repository.ProductRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class ProductService {
    private final ProductRepository productRepository;

    public ProductService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Transactional
    public ProductResponse createProduct(CreateProductRequest request, String username) {
        String code = request.code().strip().toUpperCase(Locale.ROOT);
        if (code.isEmpty() || code.length() > 50) {
            throw new InvalidProductCodeException();
        }
        if (productRepository.existsByCode(code)) {
            throw new ProductCodeAlreadyExistsException(code);
        }
        ProductEntity product = new ProductEntity(code, request.name(), request.price(), Instant.now(), username);
        ProductEntity savedProduct = productRepository.save(product);
        return toResponse(savedProduct);
    }

    @Transactional(readOnly = true)
    public ProductResponse findProductById(Long productId) {
        ProductEntity product = productRepository.findById(productId).orElseThrow(() ->
                new ProductNotFoundException(productId));
        return toResponse(product);
    }

    @Transactional(readOnly = true)
    public ProductPageResponse findProducts(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new InvalidPaginationException();
        }
        if ((long) page * size > Integer.MAX_VALUE) {
            long total = productRepository.count();
            if ((long) page * size < total) {
                throw new InvalidPaginationException();
            }
            int totalPages = (int) Math.min(Integer.MAX_VALUE, total / size + (total % size == 0 ? 0 : 1));
            return new ProductPageResponse(List.of(), page, size, total, totalPages, true);
        }
        Page<ProductEntity> products = productRepository.findAll(
                PageRequest.of(page, size, Sort.by("code", "id")));
        List<ProductResponse> responses = new ArrayList<>();
        for (ProductEntity product : products) {
            responses.add(toResponse(product));
        }
        return new ProductPageResponse(responses, products.getNumber(), products.getSize(), products.getTotalElements(), products.getTotalPages(), products.isLast());
    }

    @Transactional
    public ProductResponse updateProduct(Long productId, UpdateProductRequest request) {
        ProductEntity product =  productRepository.findByIdForUpdate(productId).orElseThrow(() -> {
          return new ProductNotFoundException(productId);
        });
        product.updateDetails(request.name(), request.price(), request.active());

        return toResponse(product);
    }

    private ProductResponse toResponse(ProductEntity product) {
        return new ProductResponse(product.getId(), product.getCode(), product.getName(), product.getPrice(),
                product.isActive(), product.getStockQuantity(), product.getCreatedAt(), product.getCreatedBy());
    }
}
