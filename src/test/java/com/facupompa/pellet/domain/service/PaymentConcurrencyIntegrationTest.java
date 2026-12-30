package com.facupompa.pellet.domain.service;

import com.facupompa.pellet.domain.dto.CancelPaymentRequest;
import com.facupompa.pellet.domain.dto.CreatePaymentRequest;
import com.facupompa.pellet.domain.dto.PaymentResponse;
import com.facupompa.pellet.domain.exception.PaymentAlreadyCancelledException;
import com.facupompa.pellet.domain.exception.PaymentExceedsBalanceException;
import com.facupompa.pellet.domain.model.PaymentMethod;
import com.facupompa.pellet.persistence.entity.CustomerEntity;
import com.facupompa.pellet.persistence.entity.DebtEntity;
import com.facupompa.pellet.persistence.repository.CustomerRepository;
import com.facupompa.pellet.persistence.repository.DebtRepository;
import com.facupompa.pellet.persistence.repository.PaymentRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Timeout(25)
class PaymentConcurrencyIntegrationTest {
    @Autowired private PaymentService payments;
    @Autowired private DebtService balances;
    @Autowired private CustomerRepository customers;
    @Autowired private DebtRepository debts;
    @Autowired private PaymentRepository records;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager manager;
    private Long debtId;
    private Long customerId;

    @BeforeEach
    void createDebt() {
        var customer = customers.save(new CustomerEntity("Cliente de prueba de concurrencia"));
        customerId = customer.getId();
        debtId = debts.save(new DebtEntity(customer, "Prueba de cobros simultáneos",
                new BigDecimal("10000.00"), LocalDate.now().plusMonths(1))).getId();
    }

    @AfterEach
    void removeFixtures() {
        new TransactionTemplate(manager).executeWithoutResult(tx -> {
            jdbc.update("DELETE FROM payments WHERE debt_id = ?", debtId);
            debts.deleteById(debtId);
            customers.deleteById(customerId);
        });
    }

    private PaymentResponse pay(int amount, String actor) {
        return pay(amount, actor, UUID.randomUUID());
    }

    private PaymentResponse pay(int amount, String actor, UUID key) {
        return payments.registerPayment(new CreatePaymentRequest(debtId, BigDecimal.valueOf(amount),
                PaymentMethod.CASH), actor, key);
    }

    // La primera operación ya retornó, pero la transacción externa conserva su bloqueo hasta el commit.
    private <T> Future<T> overlap(Runnable first, Supplier<T> second) throws Exception {
        var transaction = new TransactionTemplate(manager);
        var waitingPid = new CompletableFuture<Integer>();
        try (var executor = Executors.newSingleThreadExecutor()) {
            Future<T> pending = transaction.execute(tx -> {
                first.run();
                int holder = jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
                Future<T> future = executor.submit(() -> transaction.execute(other -> {
                    waitingPid.complete(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                    return second.get();
                }));
                int waiter = waitingPid.orTimeout(5, TimeUnit.SECONDS).join();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while (System.nanoTime() < deadline && !future.isDone()) {
                    if (Boolean.TRUE.equals(jdbc.queryForObject(
                            "SELECT ? = ANY(pg_blocking_pids(?))", Boolean.class, holder, waiter))) {
                        return future;
                    }
                    try {
                        Thread.sleep(20);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                }
                throw new AssertionError("La segunda operación no esperó el bloqueo de la primera en PostgreSQL");
            });
            return pending;
        }
    }

    private void assertBalance(int remaining, int count) {
        assertEquals(0, BigDecimal.valueOf(remaining).compareTo(balances.findDebtBalanceById(debtId).remainingBalance()));
        assertEquals(count, records.findAllByDebtId(debtId).size());
    }

    @Test
    void simultaneousRetriesReturnTheSamePaymentEvenWhenFullyPaid() throws Exception {
        UUID key = UUID.randomUUID();
        var original = new CompletableFuture<PaymentResponse>();
        var retry = overlap(() -> original.complete(pay(10000, "operador", key)),
                () -> pay(10000, "operador", key));
        assertEquals(original.get(), retry.get());
        assertBalance(0, 1);
    }

    @Test
    void differentDebtsCompetingForOneKeyCannotBothCommit() throws Exception {
        var other = debts.save(new DebtEntity(customers.findById(customerId).orElseThrow(),
                "Otra deuda", BigDecimal.TEN, LocalDate.now().plusMonths(1)));
        try {
            UUID key = UUID.randomUUID();
            var request = new CreatePaymentRequest(other.getId(), BigDecimal.ONE, PaymentMethod.CASH);
            var second = overlap(() -> pay(1000, "operador", key),
                    () -> payments.registerPayment(request, "operador", key));
            var failure = assertThrows(ExecutionException.class, second::get);
            assertInstanceOf(DataIntegrityViolationException.class, failure.getCause());
            assertTrue(records.findAllByDebtId(other.getId()).isEmpty());
            assertBalance(9000, 1);
        } finally {
            jdbc.update("DELETE FROM payments WHERE debt_id = ?", other.getId());
            debts.deleteById(other.getId());
        }
    }

    @Test
    void cancelledPaymentCannotBeRecreatedByRetry() {
        UUID key = UUID.randomUUID();
        var original = pay(1000, "operador", key);
        payments.cancelPayment(original.id(), new CancelPaymentRequest("Error"), "admin");
        assertEquals(original, pay(1000, "operador", key));
        assertBalance(10000, 1);
    }

    @Test
    void rejectedAttemptDoesNotConsumeKey() {
        UUID key = UUID.randomUUID();
        assertThrows(PaymentExceedsBalanceException.class, () -> pay(11000, "operador", key));
        pay(10000, "operador", key);
        assertBalance(0, 1);
    }

    @Test
    void secondPaymentCannotSpendTheSameBalance() throws Exception {
        var second = overlap(() -> pay(7000, "primero"), () -> pay(7000, "segundo"));
        var failure = assertThrows(ExecutionException.class, second::get);
        assertInstanceOf(PaymentExceedsBalanceException.class, failure.getCause());
        assertBalance(3000, 1);
    }

    @Test
    void bothPaymentsCanCompleteWhenTheyFit() throws Exception {
        var second = overlap(() -> pay(5000, "primero"), () -> pay(5000, "segundo"));
        assertEquals("segundo", second.get().registeredBy());
        assertBalance(0, 2);
    }

    @Test
    void competingCancellationsPreserveFirstAudit() throws Exception {
        Long id = pay(7000, "operador").id();
        var second = overlap(() -> payments.cancelPayment(id, new CancelPaymentRequest("Duplicado"), "admin-1"),
                () -> payments.cancelPayment(id, new CancelPaymentRequest("Otro motivo"), "admin-2"));
        var failure = assertThrows(ExecutionException.class, second::get);
        assertInstanceOf(PaymentAlreadyCancelledException.class, failure.getCause());
        var stored = records.findById(id).orElseThrow();
        assertEquals("admin-1", stored.getCancelledBy());
        assertEquals("Duplicado", stored.getCancellationReason());
        assertNotNull(stored.getCancelledAt());
        assertBalance(10000, 1);
    }

    @Test
    void newPaymentSeesBalanceRecoveredByPendingCancellation() throws Exception {
        Long id = pay(8000, "operador").id();
        var second = overlap(() -> payments.cancelPayment(id, new CancelPaymentRequest("Error"), "admin"),
                () -> pay(9000, "operador"));
        assertNotNull(second.get().id());
        assertBalance(1000, 2);
    }

    @Test
    void cancellationAfterAConcurrentPaymentRestoresOnlyTheOriginalAmount() throws Exception {
        Long id = pay(6000, "operador").id();
        var second = overlap(() -> pay(4000, "operador"),
                () -> payments.cancelPayment(id, new CancelPaymentRequest("Error"), "admin"));
        assertEquals(id, second.get().paymentId());
        assertBalance(6000, 2);
    }
}
