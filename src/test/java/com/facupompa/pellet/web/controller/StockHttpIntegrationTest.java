package com.facupompa.pellet.web.controller;

import com.facupompa.pellet.domain.dto.*;
import com.facupompa.pellet.domain.model.*;
import com.facupompa.pellet.domain.service.*;
import com.facupompa.pellet.persistence.entity.UserEntity;
import com.facupompa.pellet.persistence.repository.*;
import com.facupompa.pellet.web.security.JsonWebTokenUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@Transactional
class StockHttpIntegrationTest {
    @Autowired private WebApplicationContext context;
    @Autowired private ProductService products;
    @Autowired private StockService stock;
    @Autowired private StockMovementRepository movements;
    @Autowired private UserRepository users;
    @Autowired private JsonWebTokenUtils jwt;
    private MockMvc mvc;
    private Long id;
    private String admin;
    private String adminName;
    private String operator;
    private String url;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        String suffix = UUID.randomUUID().toString();
        adminName = "stock-admin-" + suffix;
        String operatorName = "stock-operator-" + suffix;
        users.save(new UserEntity(adminName, "unused-test-hash", UserRole.ADMIN));
        users.save(new UserEntity(operatorName, "unused-test-hash", UserRole.OPERATOR));
        users.flush();
        admin = "Bearer " + jwt.create(adminName);
        operator = "Bearer " + jwt.create(operatorName);
        id = products.createProduct(new CreateProductRequest("HTTP-" + suffix, "Producto stock", BigDecimal.TEN), adminName).id();
        url = "/api/products/" + id;
    }

    private void postMovement(String type, String quantity, int expected, String error) throws Exception {
        var result = mvc.perform(post(url + "/stock-movements").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"" + type + "\",\"quantity\":" + quantity + ",\"reason\":\"Prueba HTTP\"}"))
                .andExpect(status().is(expected));
        if (error != null) result.andExpect(jsonPath("$.code").value(error));
    }

    @Test
    void adminCanRegisterAndOperatorCanConsultWithServerOwnedAudit() throws Exception {
        mvc.perform(post(url + "/stock-movements").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"INITIAL_LOAD\",\"quantity\":10,\"reason\":\"Inicio\",\"registeredBy\":\"forged\",\"previousStock\":99,\"resultingStock\":99}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.registeredBy").value(adminName))
                .andExpect(jsonPath("$.previousStock").value(0)).andExpect(jsonPath("$.resultingStock").value(10))
                .andExpect(jsonPath("$.quantity").value(10)).andExpect(jsonPath("$.registeredAt").exists());
        postMovement("ENTRY", "5", 201, null);
        postMovement("ADJUSTMENT_OUT", "2", 201, null);
        mvc.perform(get(url + "/stock").header("Authorization", operator)).andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value(id)).andExpect(jsonPath("$.stockQuantity").value(13));
        postMovement("ADJUSTMENT_IN", "2", 201, null);
        assertEquals(15, stock.findProductStock(id).stockQuantity());
    }

    @Test
    void invalidBodiesIncludingFractionalQuantitiesAreRejectedBeforeMutation() throws Exception {
        for (String quantity : new String[]{"0", "-1", "2.5", "2147483648", "null"}) {
            postMovement("ENTRY", quantity, 400, null);
        }
        postMovement("SALE", "1", 400, null);
        for (String body : new String[]{
                "{\"type\":\"ENTRY\",\"quantity\":1,\"reason\":\" \"}",
                "{\"type\":\"ENTRY\",\"quantity\":1}",
                "{\"quantity\":1,\"reason\":\"Prueba\"}",
                "{\"type\":\"ENTRY\",\"quantity\":1,\"reason\":\"" + "x".repeat(256) + "\"}"}) {
            mvc.perform(post(url + "/stock-movements").header("Authorization", admin)
                            .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        }
        assertEquals(0, stock.findProductStock(id).stockQuantity());
        assertFalse(movements.existsByProductId(id));
    }

    @Test
    void rolesAndAuthenticationProtectMovements() throws Exception {
        String body = "{\"type\":\"ENTRY\",\"quantity\":1,\"reason\":\"Prueba\"}";
        mvc.perform(post(url + "/stock-movements").header("Authorization", operator)
                        .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mvc.perform(post(url + "/stock-movements").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(url + "/stock")).andExpect(status().isUnauthorized());
        mvc.perform(get(url + "/stock").header("Authorization", "Bearer invalid"))
                .andExpect(status().isUnauthorized());
        assertFalse(movements.existsByProductId(id));
    }

    @Test
    void businessConflictsKeepStockAndInactiveProductsRemainReadable() throws Exception {
        postMovement("INITIAL_LOAD", "5", 201, null);
        postMovement("INITIAL_LOAD", "1", 409, "initial-stock-already-recorded");
        postMovement("ADJUSTMENT_OUT", "6", 409, "insufficient-stock");
        assertEquals(5, stock.findProductStock(id).stockQuantity());
        products.updateProduct(id, new UpdateProductRequest("Inactivo", BigDecimal.TEN, false));
        postMovement("ENTRY", "1", 409, "product-inactive");
        mvc.perform(get(url + "/stock").header("Authorization", operator)).andExpect(status().isOk())
                .andExpect(jsonPath("$.stockQuantity").value(5));
        products.updateProduct(id, new UpdateProductRequest("Activo", BigDecimal.TEN, true));
        postMovement("ENTRY", String.valueOf(Integer.MAX_VALUE - 5), 201, null);
        postMovement("ENTRY", "1", 409, "stock-limit-exceeded");
        assertEquals(Integer.MAX_VALUE, stock.findProductStock(id).stockQuantity());
    }

    @Test
    void missingProductReturns404ForBothEndpoints() throws Exception {
        mvc.perform(get("/api/products/-1/stock").header("Authorization", admin))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("product-not-found"));
        mvc.perform(post("/api/products/-1/stock-movements").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"ENTRY\",\"quantity\":1,\"reason\":\"Prueba\"}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("product-not-found"));
    }
}
