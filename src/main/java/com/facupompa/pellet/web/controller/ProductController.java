package com.facupompa.pellet.web.controller;

import com.facupompa.pellet.domain.dto.*;
import com.facupompa.pellet.domain.service.ProductService;
import com.facupompa.pellet.web.security.CurrentUserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/products")
public class ProductController {
    private final ProductService productService;
    private final CurrentUserService currentUserService;

    public ProductController(ProductService productService, CurrentUserService currentUserService) {
        this.productService = productService;
        this.currentUserService = currentUserService;
    }

    @PostMapping
    ResponseEntity<ProductResponse> createProduct(@Valid @RequestBody CreateProductRequest request) {
        ProductResponse product = productService.createProduct(request, currentUserService.getUsername());
        return new ResponseEntity<>(product, HttpStatus.CREATED);
    }

    @GetMapping("/{productId}")
    ResponseEntity<ProductResponse> findProductById(@PathVariable Long productId) {
        return ResponseEntity.ok(productService.findProductById(productId));
    }

    @GetMapping
    ResponseEntity<ProductPageResponse> findProducts(@RequestParam(defaultValue = "0") int page,
                                                    @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(productService.findProducts(page, size));
    }

    @PutMapping("/{productId}")
    ResponseEntity<ProductResponse> updateProduct(@PathVariable Long productId, @Valid @RequestBody UpdateProductRequest request) {
        ProductResponse product = productService.updateProduct(productId, request);

        return ResponseEntity.ok(product);
    }
}
