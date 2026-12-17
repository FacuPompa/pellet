package com.facupompa.pellet.persistence.repository;

import com.facupompa.pellet.domain.dto.AccountMovementPageResponse.Movement;
import com.facupompa.pellet.domain.dto.AccountMovementPageResponse.Type;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

@Repository
public class AccountMovementRepository {
    private static final String MOVEMENTS = """
            WITH customer_debts AS (
                SELECT d.*, s.id AS sale_id, s.registered_at AS sold_at, s.registered_by AS sold_by
                FROM debts d LEFT JOIN sales s ON s.debt_id = d.id
                WHERE d.customer_id = :customerId
            ), movements AS (
                SELECT 'CHARGE' AS type, 0 AS event_order, d.id AS event_id,
                       COALESCE(d.sold_at, d.registered_at) AS occurred_at,
                       d.original_amount AS amount, d.id AS debt_id, d.sale_id,
                       NULL::bigint AS payment_id, d.description, d.sold_by AS username
                FROM customer_debts d
                UNION ALL
                SELECT 'PAYMENT', 1, p.id, p.registered_at, -p.amount, d.id, d.sale_id,
                       p.id, 'Cobro', p.registered_by
                FROM payments p JOIN customer_debts d ON d.id = p.debt_id
                UNION ALL
                SELECT 'PAYMENT_CANCELLATION', 2, p.id, p.cancelled_at, p.amount, d.id, d.sale_id,
                       p.id, p.cancellation_reason, p.cancelled_by
                FROM payments p JOIN customer_debts d ON d.id = p.debt_id
                WHERE p.cancelled_at IS NOT NULL
            )
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public AccountMovementRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long count(Long customerId) {
        return jdbc.queryForObject(MOVEMENTS + "SELECT count(*) FROM movements",
                Map.of("customerId", customerId), Long.class);
    }

    public List<Movement> findPage(Long customerId, long offset, int size) {
        return jdbc.query(MOVEMENTS + """
                SELECT * FROM movements
                ORDER BY occurred_at DESC NULLS LAST, event_order DESC, event_id DESC
                LIMIT :size OFFSET :offset
                """, Map.of("customerId", customerId, "size", size, "offset", offset), (row, index) -> {
            OffsetDateTime date = row.getObject("occurred_at", OffsetDateTime.class);
            return new Movement(Type.valueOf(row.getString("type")), date == null ? null : date.toInstant(),
                    row.getBigDecimal("amount"), row.getLong("debt_id"), row.getObject("sale_id", Long.class),
                    row.getObject("payment_id", Long.class), row.getString("description"), row.getString("username"));
        });
    }
}
