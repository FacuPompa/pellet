package com.facupompa.pellet.web.exception;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.sql.SQLException;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class RestExceptionHandlerTest {
    @RestController
    static class FailingController {
        private final DataIntegrityViolationException exception;
        FailingController(DataIntegrityViolationException exception) { this.exception = exception; }
        @GetMapping("/failure")
        String fail() { throw exception; }
    }

    @Test
    void uniqueProductCodeFromDatabaseReturns409() throws Exception {
        var violation = new ConstraintViolationException("duplicate", new SQLException("duplicate", "23505"),
                "uq_products_code");
        var failure = new DataIntegrityViolationException("save or commit failed", new RuntimeException(violation));
        MockMvcBuilders.standaloneSetup(new FailingController(failure))
                .setControllerAdvice(new RestExceptionHandler()).build()
                .perform(get("/failure")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("product-code-already-exists"));
    }

    @Test
    void concurrentKeyCollisionAcrossDebtsReturns409() throws Exception {
        var violation = new ConstraintViolationException("duplicate", new SQLException("duplicate", "23505"),
                "uq_payments_idempotency_key");
        MockMvcBuilders.standaloneSetup(new FailingController(
                        new DataIntegrityViolationException("save failed", violation)))
                .setControllerAdvice(new RestExceptionHandler()).build()
                .perform(get("/failure")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("idempotency-key-conflict"));
    }

    @Test
    void otherConstraintsReturn500WithoutLeakingDatabaseDetails() throws Exception {
        var violation = new ConstraintViolationException("private SQL details", new SQLException("private SQL"),
                "another_constraint");
        MockMvcBuilders.standaloneSetup(new FailingController(
                        new DataIntegrityViolationException("private SQL", violation)))
                .setControllerAdvice(new RestExceptionHandler()).build()
                .perform(get("/failure")).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("data-integrity-error"))
                .andExpect(jsonPath("$.message").value("No se pudo guardar la información"));
    }
}
