package com.facupompa.pellet.domain.service;

import com.facupompa.pellet.domain.dto.*;
import com.facupompa.pellet.domain.exception.*;
import com.facupompa.pellet.domain.model.StockMovementType;
import com.facupompa.pellet.persistence.entity.ProductEntity;
import com.facupompa.pellet.persistence.repository.ProductRepository;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import com.facupompa.pellet.persistence.entity.CustomerEntity;
import com.facupompa.pellet.persistence.repository.CustomerRepository;
import com.facupompa.pellet.domain.model.PaymentMethod;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class StockIntegrationTest {
    @Autowired private StockService service;
    @Autowired private SaleService sales;
    @Autowired private CustomerRepository customers;
    @Autowired private ProductService productService;
    @Autowired private ProductRepository products;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactionManager;
    private Long productId;

    @BeforeEach
    void setUp() {
        productId = new TransactionTemplate(transactionManager).execute(tx -> products.saveAndFlush(
                new ProductEntity("ST-" + UUID.randomUUID(), "Prueba stock", BigDecimal.TEN, Instant.now(), "stock-test")).getId());
    }
    @AfterEach
    void cleanUp() {
        // Solo elimina el fixture creado por este test; permite transacciones paralelas reales.
        new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
            jdbc.update("DELETE FROM stock_movements WHERE product_id = ?", productId);
            jdbc.update("DELETE FROM products WHERE id = ?", productId);
        });
    }
    private CreateStockMovementRequest request(StockMovementType type, int quantity) {
        return new CreateStockMovementRequest(type, BigDecimal.valueOf(quantity), "Prueba stock");
    }
    private StockMovementResponse move(StockMovementType type, int quantity) {
        return service.registerMovement(productId, request(type, quantity), "stock-test");
    }
    private int count() {
        return jdbc.queryForObject("SELECT count(*) FROM stock_movements WHERE product_id = ?", Integer.class, productId);
    }

    @Test
    void storesSequenceAndReconstructibleStockWithActorAndDate() {
        var initial = move(StockMovementType.INITIAL_LOAD, 10);
        var entry = move(StockMovementType.ENTRY, 5);
        var adjustment = move(StockMovementType.ADJUSTMENT_OUT, 2);
        assertEquals(0, initial.previousStock());
        assertEquals(10, initial.resultingStock());
        assertEquals(10, entry.previousStock());
        assertEquals(15, adjustment.previousStock());
        assertEquals(13, adjustment.resultingStock());
        assertEquals(13, service.findProductStock(productId).stockQuantity());
        assertEquals(3, count());
        Integer reconstructed = jdbc.queryForObject("SELECT sum(CASE WHEN type = 'ADJUSTMENT_OUT' THEN -quantity ELSE quantity END) FROM stock_movements WHERE product_id = ?", Integer.class, productId);
        assertEquals(13, reconstructed);
        assertEquals("stock-test", jdbc.queryForObject("SELECT registered_by FROM stock_movements WHERE id = ?", String.class, initial.id()));
        assertNotNull(jdbc.queryForObject("SELECT registered_at FROM stock_movements WHERE id = ?", java.sql.Timestamp.class, initial.id()));
        assertEquals(BigDecimal.TEN.setScale(2), productService.findProductById(productId).price());
    }

    @Test
    void onlyFirstMovementCanBeInitialEvenIfStockReturnsToZero() {
        move(StockMovementType.ENTRY, 5);
        move(StockMovementType.ADJUSTMENT_OUT, 5);
        assertThrows(InitialStockAlreadyRecordedException.class, () -> move(StockMovementType.INITIAL_LOAD, 1));
        assertEquals(2, count());
        assertEquals(0, service.findProductStock(productId).stockQuantity());
    }

    @Test
    void failuresDoNotCreateMovementsOrChangeStockAndInactiveRemainsReadable() {
        move(StockMovementType.INITIAL_LOAD, 5);
        assertThrows(InitialStockAlreadyRecordedException.class, () -> move(StockMovementType.INITIAL_LOAD, 5));
        assertThrows(InsufficientStockException.class, () -> move(StockMovementType.ADJUSTMENT_OUT, 6));
        productService.updateProduct(productId, new UpdateProductRequest("Inactivo", BigDecimal.TEN, false));
        assertThrows(ProductInactiveException.class, () -> move(StockMovementType.ENTRY, 1));
        assertEquals(5, service.findProductStock(productId).stockQuantity());
        assertEquals(1, count());
        assertThrows(ProductNotFoundException.class, () -> service.findProductStock(-1L));
        assertThrows(ProductNotFoundException.class, () -> service.registerMovement(-1L, request(StockMovementType.ENTRY, 1), "stock-test"));
    }

    @Test
    void failedMovementInsertRollsBackStockUpdate() {
        move(StockMovementType.INITIAL_LOAD, 5);
        // Invocación Java directa: un motivo inválido alcanza la restricción NOT NULL.
        assertThrows(DataIntegrityViolationException.class, () -> service.registerMovement(productId,
                new CreateStockMovementRequest(StockMovementType.ENTRY, BigDecimal.ONE, null), "stock-test"));
        assertEquals(5, service.findProductStock(productId).stockQuantity());
        assertEquals(1, count());
    }

    @Test
    void databaseRejectsInconsistentLedgerEntry() {
        assertThrows(DataIntegrityViolationException.class, () -> new TransactionTemplate(transactionManager).executeWithoutResult(tx ->
                jdbc.update("INSERT INTO stock_movements(product_id,type,quantity,reason,registered_at,registered_by,previous_stock,resulting_stock) VALUES (?, 'ENTRY', 5, 'Prueba', now(), 'stock-test', 0, 4)", productId)));
        assertEquals(0, count());
        assertEquals(0, service.findProductStock(productId).stockQuantity());
    }

    @Test
    @Timeout(20)
    void rowLockBlocksSecondWithdrawalAndPreventsNegativeStock() throws Exception {
        move(StockMovementType.INITIAL_LOAD, 5);
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch secondStarted = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = executor.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
                products.findByIdForUpdate(productId).orElseThrow();
                locked.countDown();
                await(release);
                move(StockMovementType.ADJUSTMENT_OUT, 4);
            }));
            assertTrue(locked.await(5, TimeUnit.SECONDS));
            Future<?> second = executor.submit(() -> {
                secondStarted.countDown();
                return move(StockMovementType.ADJUSTMENT_OUT, 4);
            });
            assertTrue(secondStarted.await(5, TimeUnit.SECONDS));
            assertThrows(TimeoutException.class, () -> second.get(200, TimeUnit.MILLISECONDS));
            release.countDown();
            first.get(5, TimeUnit.SECONDS);
            ExecutionException failure = assertThrows(ExecutionException.class, () -> second.get(5, TimeUnit.SECONDS));
            assertInstanceOf(InsufficientStockException.class, failure.getCause());
            assertEquals(1, service.findProductStock(productId).stockQuantity());
            assertEquals(2, count());
        } finally {
            release.countDown();
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    @Test
    @Timeout(20)
    void concurrentEntriesDoNotLoseStock() throws Exception {
        move(StockMovementType.INITIAL_LOAD, 10);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Callable<StockMovementResponse> task = () -> { await(start); return move(StockMovementType.ENTRY, 5); };
            Future<StockMovementResponse> first = executor.submit(task);
            Future<StockMovementResponse> second = executor.submit(task);
            start.countDown();
            Set<Integer> previous = Set.of(first.get(5, TimeUnit.SECONDS).previousStock(), second.get(5, TimeUnit.SECONDS).previousStock());
            assertEquals(Set.of(10, 15), previous);
            assertEquals(20, service.findProductStock(productId).stockQuantity());
            assertEquals(3, count());
        } finally { executor.shutdownNow(); assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS)); }
    }

    @Test
    @Timeout(20)
    void productEditUsesSameLockAndPreservesConcurrentStock() throws Exception {
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch editing = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> movement = executor.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
                products.findByIdForUpdate(productId).orElseThrow();
                locked.countDown();
                await(release);
                move(StockMovementType.ENTRY, 7);
            }));
            assertTrue(locked.await(5, TimeUnit.SECONDS));
            Future<?> edit = executor.submit(() -> {
                editing.countDown();
                return productService.updateProduct(productId, new UpdateProductRequest("Editado", new BigDecimal("20.50"), false));
            });
            assertTrue(editing.await(5, TimeUnit.SECONDS));
            assertThrows(TimeoutException.class, () -> edit.get(200, TimeUnit.MILLISECONDS));
            release.countDown();
            movement.get(5, TimeUnit.SECONDS);
            edit.get(5, TimeUnit.SECONDS);
            assertEquals(7, service.findProductStock(productId).stockQuantity());
            var p = productService.findProductById(productId);
            assertEquals("Editado", p.name());
            assertFalse(p.active());
            assertEquals(1, count());
        } finally { release.countDown(); executor.shutdownNow(); assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS)); }
    }

    private static void await(CountDownLatch latch) {
        try { if (!latch.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Timeout de coordinación del test"); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException(e); }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void insufficientSecondProductRollsBackSaleLinesAndFirstWithdrawal(boolean onAccount) {
        move(StockMovementType.ENTRY, 10);
        Long otherId = products.saveAndFlush(new ProductEntity("ST-" + UUID.randomUUID(),
                "Sin stock", BigDecimal.TEN, Instant.now(), "stock-test")).getId();
        String actor = "stock-sale-" + UUID.randomUUID();
        Long customerId = onAccount ? customers.saveAndFlush(new CustomerEntity("Mayorista rollback")).getId() : null;
        try {
            var request = new CreateSaleRequest(onAccount ? null : PaymentMethod.CASH, customerId, null,
                    List.of(new CreateSaleRequest.Item(otherId, BigDecimal.ONE),
                            new CreateSaleRequest.Item(productId, BigDecimal.valueOf(2))));
            assertThrows(InsufficientStockException.class, () -> sales.registerSale(request, actor, UUID.randomUUID()));
            assertEquals(10, service.findProductStock(productId).stockQuantity());
            assertEquals(0, service.findProductStock(otherId).stockQuantity());
            assertEquals(1, count());
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM sales WHERE registered_by = ?",
                    Integer.class, actor));
            if (onAccount) {
                assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM debts WHERE customer_id = ?",
                        Integer.class, customerId));
            }
        } finally {
            if (onAccount) {
                customers.deleteById(customerId);
            }
            jdbc.update("DELETE FROM products WHERE id = ?", otherId);
        }
    }
}
