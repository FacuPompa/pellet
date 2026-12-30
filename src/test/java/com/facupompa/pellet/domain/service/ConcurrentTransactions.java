package com.facupompa.pellet.domain.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.*;
import java.util.function.Supplier;

final class ConcurrentTransactions {
    private ConcurrentTransactions() {}

    // La primera operación ya retornó, pero la transacción externa conserva su bloqueo hasta el commit.
    static <T> Future<T> overlap(PlatformTransactionManager manager, JdbcTemplate jdbc,
                                 Runnable first, Supplier<T> second) throws Exception {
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
}
