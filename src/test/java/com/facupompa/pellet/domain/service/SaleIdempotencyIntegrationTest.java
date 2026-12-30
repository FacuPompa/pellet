package com.facupompa.pellet.domain.service;

import com.facupompa.pellet.domain.dto.CreateProductRequest;
import com.facupompa.pellet.domain.dto.CreateSaleRequest;
import com.facupompa.pellet.domain.dto.CreateStockMovementRequest;
import com.facupompa.pellet.domain.exception.InsufficientStockException;
import com.facupompa.pellet.domain.exception.SaleKeyConflictException;
import com.facupompa.pellet.domain.model.PaymentMethod;
import com.facupompa.pellet.domain.model.StockMovementType;
import com.facupompa.pellet.persistence.entity.CustomerEntity;
import com.facupompa.pellet.persistence.repository.CustomerRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Timeout(25)
class SaleIdempotencyIntegrationTest {
    @Autowired private SaleService sales;
    @Autowired private ProductService products;
    @Autowired private CustomerRepository customers;
    @Autowired private StockService stock;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager manager;
    private final UUID key = UUID.randomUUID();
    private final String actor = "sales-" + key;
    private Long product;
    private Long customer;

    @BeforeEach
    void setUp() {
        product = createProduct();
        customer = customers.saveAndFlush(new CustomerEntity("Cliente reenvío")).getId();
    }

    private Long createProduct() {
        Long id = products.createProduct(new CreateProductRequest("IDEM-" + UUID.randomUUID(),
                "Bolsa", new BigDecimal("10.00")), actor).id();
        stock.registerMovement(id, new CreateStockMovementRequest(StockMovementType.ENTRY,
                BigDecimal.TEN, "Preparación"), actor);
        return id;
    }

    @AfterEach
    void removeFixtures() {
        new TransactionTemplate(manager).executeWithoutResult(tx -> {
            jdbc.update("DELETE FROM stock_movements WHERE registered_by = ?", actor);
            jdbc.update("DELETE FROM sale_items WHERE sale_id IN (SELECT id FROM sales WHERE registered_by = ?)", actor);
            jdbc.update("DELETE FROM sales WHERE registered_by = ?", actor);
            jdbc.update("DELETE FROM debts WHERE customer_id = ?", customer);
            jdbc.update("DELETE FROM products WHERE created_by = ?", actor);
            customers.deleteById(customer);
        });
    }

    private CreateSaleRequest onAccount(int quantity) {
        return new CreateSaleRequest(null, customer, null,
                List.of(new CreateSaleRequest.Item(product, BigDecimal.valueOf(quantity))));
    }

    private void assertSingleSale() {
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM sales WHERE registered_by = ?", Integer.class, actor));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM debts WHERE customer_id = ?", Integer.class, customer));
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM stock_movements WHERE product_id = ? AND type = 'SALE'", Integer.class, product));
    }

    @Test
    void concurrentRetriesReturnOneSaleAndOneDebt() throws Exception {
        var request = onAccount(2);
        var retry = ConcurrentTransactions.overlap(manager, jdbc,
                () -> sales.registerSale(request, actor, key),
                () -> sales.registerSale(request, actor, key));
        var result = retry.get();
        assertNotNull(result.debtId());
        assertEquals(sales.findSale(result.id()), result);
        assertEquals(8, stock.findProductStock(product).stockQuantity());
        assertSingleSale();
    }

    @Test
    void sameKeySerializesEvenWhenProductsDoNotOverlap() throws Exception {
        Long other = createProduct();
        var changed = new CreateSaleRequest(PaymentMethod.CASH,
                List.of(new CreateSaleRequest.Item(other, BigDecimal.ONE)));
        var conflict = ConcurrentTransactions.overlap(manager, jdbc,
                () -> sales.registerSale(onAccount(2), actor, key),
                () -> sales.registerSale(changed, actor, key));
        var failure = assertThrows(ExecutionException.class, conflict::get);
        assertInstanceOf(SaleKeyConflictException.class, failure.getCause());
        assertEquals(10, stock.findProductStock(other).stockQuantity());
        assertEquals(8, stock.findProductStock(product).stockQuantity());
        assertSingleSale();
    }

    @Test
    void rollbackDoesNotConsumeKeyAndRetryCanSellLastUnits() {
        var request = onAccount(11);
        assertThrows(InsufficientStockException.class, () -> sales.registerSale(request, actor, key));
        assertEquals(10, stock.findProductStock(product).stockQuantity());
        stock.registerMovement(product, new CreateStockMovementRequest(StockMovementType.ENTRY,
                BigDecimal.ONE, "Reposición"), actor);
        var original = sales.registerSale(request, actor, key);
        assertEquals(original, sales.registerSale(request, actor, key));
        assertEquals(0, stock.findProductStock(product).stockQuantity());
        assertSingleSale();
    }
}
