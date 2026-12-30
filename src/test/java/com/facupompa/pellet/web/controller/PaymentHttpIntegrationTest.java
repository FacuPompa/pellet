package com.facupompa.pellet.web.controller;

import com.facupompa.pellet.domain.dto.CreateCustomerRequest;
import com.facupompa.pellet.domain.dto.CreateDebtRequest;
import com.facupompa.pellet.domain.model.UserRole;
import com.facupompa.pellet.domain.service.CustomerService;
import com.facupompa.pellet.domain.service.DebtService;
import com.facupompa.pellet.persistence.entity.UserEntity;
import com.facupompa.pellet.persistence.repository.PaymentRepository;
import com.facupompa.pellet.persistence.repository.UserRepository;
import com.facupompa.pellet.web.security.JsonWebTokenUtils;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@Transactional
class PaymentHttpIntegrationTest {
    @Autowired private WebApplicationContext context;
    @Autowired private CustomerService customers;
    @Autowired private DebtService debts;
    @Autowired private PaymentRepository payments;
    @Autowired private EntityManager entityManager;
    @Autowired private UserRepository users;
    @Autowired private JsonWebTokenUtils jwt;
    private MockMvc mvc;
    private String operator;
    private Long customerId;
    private Long debtId;
    private final String key = UUID.randomUUID().toString();

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        operator = newOperator();
        customerId = customers.createCustomer(new CreateCustomerRequest("Prueba de reenvíos")).id();
        debtId = createDebt();
    }

    private String newOperator() {
        String name = "operador-" + UUID.randomUUID();
        users.saveAndFlush(new UserEntity(name, "unused-test-hash", UserRole.OPERATOR));
        return "Bearer " + jwt.create(name);
    }

    private Long createDebt() {
        return debts.registerDebt(new CreateDebtRequest(customerId, "Prueba", BigDecimal.TEN, null)).id();
    }

    private ResultActions pay(String token, String header, Long debt, String amount, String method) throws Exception {
        var request = post("/api/payments").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"debtId":%d,"amount":%s,"paymentMethod":"%s"}
                        """.formatted(debt, amount, method));
        if (header != null) request.header("Idempotency-Key", header);
        return mvc.perform(request);
    }

    @Test
    void missingOrMalformedKeyDoesNotRegisterPayment() throws Exception {
        pay(operator, null, debtId, "5", "CASH").andExpect(status().isBadRequest());
        pay(operator, "1-2-3-4-5", debtId, "5", "CASH").andExpect(status().isBadRequest());
        assertEquals(0, payments.findAllByDebtId(debtId).size());
    }

    @Test
    void retryReturnsOriginalResponseAndNewKeyAllowsAnotherEqualPayment() throws Exception {
        String original = pay(operator, key, debtId, "5", "CASH").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        entityManager.flush();
        entityManager.clear();
        pay(operator, key, debtId, "5.00", "CASH").andExpect(status().isCreated())
                .andExpect(content().string(original));
        pay(operator, UUID.randomUUID().toString(), debtId, "5", "CASH").andExpect(status().isCreated());
        assertEquals(2, payments.findAllByDebtId(debtId).size());
    }

    @Test
    void changedRequestOrActorCannotReuseKey() throws Exception {
        Long otherDebt = createDebt();
        String otherOperator = newOperator();
        pay(operator, key, debtId, "5", "CASH").andExpect(status().isCreated());
        pay(operator, key, debtId, "6", "CASH").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("idempotency-key-conflict"));
        pay(operator, key, debtId, "5", "CARD").andExpect(status().isConflict());
        pay(operator, key, otherDebt, "5", "CASH").andExpect(status().isConflict());
        pay(otherOperator, key, debtId, "5", "CASH").andExpect(status().isConflict());
        assertEquals(1, payments.findAllByDebtId(debtId).size());
        assertEquals(0, payments.findAllByDebtId(otherDebt).size());
    }
}
