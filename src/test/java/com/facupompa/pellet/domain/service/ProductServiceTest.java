package com.facupompa.pellet.domain.service;

import com.facupompa.pellet.domain.dto.CreateProductRequest;
import com.facupompa.pellet.domain.exception.ProductCodeAlreadyExistsException;
import com.facupompa.pellet.persistence.entity.ProductEntity;
import com.facupompa.pellet.persistence.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ProductServiceTest {
    @Test
    void normalizesCodeBeforeCheckingAndSaving() {
        ProductRepository repository = mock(ProductRepository.class);
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var response = new ProductService(repository).createProduct(
                new CreateProductRequest(" race ", "Producto", BigDecimal.TEN), "admin");
        assertEquals("RACE", response.code());
        verify(repository).existsByCode("RACE");
        verify(repository).save(any(ProductEntity.class));
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void existingCodeIsRejectedBeforeSaving() {
        ProductRepository repository = mock(ProductRepository.class);
        when(repository.existsByCode("CODE")).thenReturn(true);
        assertThrows(ProductCodeAlreadyExistsException.class,
                () -> new ProductService(repository).createProduct(
                        new CreateProductRequest("CODE", "Producto", BigDecimal.TEN), "admin"));
        verify(repository, never()).save(any());
    }
}
