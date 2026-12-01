package com.facupompa.pellet.web.controller;

import com.facupompa.pellet.domain.dto.*;
import com.facupompa.pellet.domain.model.UserRole;
import com.facupompa.pellet.domain.service.ProductService;
import com.facupompa.pellet.persistence.entity.UserEntity;
import com.facupompa.pellet.persistence.repository.ProductRepository;
import com.facupompa.pellet.persistence.repository.UserRepository;
import com.facupompa.pellet.web.security.JsonWebTokenUtils;
import jakarta.persistence.EntityManager;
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
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@Transactional
class ProductCatalogIntegrationTest {
    @Autowired private WebApplicationContext context;
    @Autowired private ProductService service;
    @Autowired private ProductRepository products;
    @Autowired private UserRepository users;
    @Autowired private JsonWebTokenUtils jwt;
    @Autowired private EntityManager entityManager;
    private MockMvc mvc;
    private String adminToken;
    private String operatorToken;
    private String adminName;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        String suffix = UUID.randomUUID().toString();
        adminName = "catalog-admin-" + suffix;
        String operatorName = "catalog-operator-" + suffix;
        // Hash ficticio: estos tests autentican con JWT y no invocan el login.
        users.save(new UserEntity(adminName, "unused-test-hash", UserRole.ADMIN));
        users.save(new UserEntity(operatorName, "unused-test-hash", UserRole.OPERATOR));
        users.flush();
        adminToken = "Bearer " + jwt.create(adminName);
        operatorToken = "Bearer " + jwt.create(operatorName);
    }

    private ProductResponse create(String code) {
        return service.createProduct(new CreateProductRequest(code, "Alimento de prueba",
                new BigDecimal("12500.25")), adminName);
    }

    @Test
    void adminCanCreateWithNormalizedCodeAndServerOwnedDefaults() throws Exception {
        mvc.perform(post("/api/products").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":" cat-001 ","name":"Alimento","price":12500.25}
                                """))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.code").value("CAT-001"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.stockQuantity").value(0))
                .andExpect(jsonPath("$.createdBy").value(adminName))
                .andExpect(jsonPath("$.createdAt").exists());
    }

    @Test
    void productDataShouldSurvivePersistenceContextReload() {
        Instant before = Instant.now();
        ProductResponse created = create(" reload-001 ");
        entityManager.flush();
        entityManager.clear();
        ProductResponse found = service.findProductById(created.id());
        assertEquals("RELOAD-001", found.code());
        assertEquals(adminName, found.createdBy());
        assertTrue(found.active());
        assertEquals(0, found.stockQuantity());
        assertEquals(0, new BigDecimal("12500.25").compareTo(found.price()));
        assertFalse(found.createdAt().isBefore(before.minusMillis(1)));
    }

    @Test
    void normalizedDuplicateShouldReturn409() throws Exception {
        create("DUP-001");
        mvc.perform(post("/api/products").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":" dup-001 ","name":"Otro","price":10}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("product-code-already-exists"));
    }

    @Test
    void operatorCanReadAndUnknownProductReturns404() throws Exception {
        ProductResponse product = create("READ-001");
        mvc.perform(get("/api/products/" + product.id()).header("Authorization", operatorToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value("READ-001"));
        mvc.perform(get("/api/products/-1").header("Authorization", operatorToken))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("product-not-found"));
    }

    @Test
    void catalogueShouldBeOrderedAndPaginated() throws Exception {
        long initialCount = products.count();
        // ! ordena antes que los códigos habituales; los IDs verifican el resultado filtrado.
        create("!CAT-C");
        create("!CAT-A");
        create("!CAT-B");
        ProductPageResponse all = service.findProducts(0, 100);
        var codes = all.content().stream().map(ProductResponse::code).toList();
        var testCodes = codes.stream().filter(c -> c.startsWith("!CAT-")).toList();
        assertEquals(java.util.List.of("!CAT-A", "!CAT-B", "!CAT-C"), testCodes);
        assertEquals(initialCount + 3, all.totalElements());
        mvc.perform(get("/api/products").header("Authorization", operatorToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20));
        mvc.perform(get("/api/products").param("page", "1").param("size", "1")
                        .header("Authorization", operatorToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.page").value(1));
        mvc.perform(get("/api/products").param("page", "2147483647").param("size", "100")
                        .header("Authorization", operatorToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty());
    }

    @Test
    void invalidBodiesShouldReturn400WithoutCreatingProducts() throws Exception {
        long count = products.count();
        for (String body : new String[]{
                "{\"code\":\"\",\"name\":\"Alimento\",\"price\":10}",
                "{\"code\":\"BAD\",\"name\":\" \",\"price\":10}",
                "{\"code\":\"BAD\",\"name\":\"Alimento\",\"price\":0}",
                "{\"code\":\"BAD\",\"name\":\"Alimento\",\"price\":-1}",
                "{\"code\":\"BAD\",\"name\":\"Alimento\",\"price\":1.001}",
                "{\"code\":\"BAD\",\"name\":\"Alimento\"}",
                "{\"code\":\"" + "x".repeat(51) + "\",\"name\":\"Alimento\",\"price\":10}",
                "{\"code\":\"" + "ß".repeat(26) + "\",\"name\":\"Alimento\",\"price\":10}"}) {
            mvc.perform(post("/api/products").header("Authorization", adminToken)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        assertEquals(count, products.count());
    }

    @Test
    void paginationShouldRejectInvalidAndNonNumericParameters() throws Exception {
        for (String query : new String[]{"page=-1", "size=0", "size=101"}) {
            mvc.perform(get("/api/products?" + query).header("Authorization", operatorToken))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("invalid-pagination"));
        }
        mvc.perform(get("/api/products?page=hola").header("Authorization", operatorToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void authenticationAndRolesShouldProtectWrites() throws Exception {
        long count = products.count();
        String body = "{\"code\":\"DENIED\",\"name\":\"Alimento\",\"price\":10}";
        mvc.perform(post("/api/products").header("Authorization", operatorToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/products")).andExpect(status().isUnauthorized());
        assertEquals(count, products.count());
    }

    @Test
    void deletesRemainDisabled() throws Exception {
        ProductResponse product = create("NOEDIT-001");
        mvc.perform(delete("/api/products/" + product.id()).header("Authorization", adminToken))
                .andExpect(status().isForbidden());
        assertEquals("NOEDIT-001", service.findProductById(product.id()).code());
    }
    @Test
    void adminCanEditWithoutChangingCodeStockOrCreationMetadata() throws Exception {
        ProductResponse created = create("EDIT-001");
        // Fixture sintético para verificar preservación de existencias no nulas.
        entityManager.createNativeQuery("UPDATE products SET stock_quantity = 7 WHERE id = :id")
                .setParameter("id", created.id()).executeUpdate();
        entityManager.clear();
        ProductResponse before = service.findProductById(created.id());
        mvc.perform(put("/api/products/" + created.id()).header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Nuevo nombre\",\"price\":13500.50,\"active\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Nuevo nombre"))
                .andExpect(jsonPath("$.active").value(false)).andExpect(jsonPath("$.stockQuantity").value(7));
        entityManager.flush();
        entityManager.clear();
        ProductResponse after = service.findProductById(created.id());
        assertEquals(before.code(), after.code());
        assertEquals(before.createdAt(), after.createdAt());
        assertEquals(before.createdBy(), after.createdBy());
        assertEquals(7, after.stockQuantity());
        assertEquals(0, new BigDecimal("13500.50").compareTo(after.price()));
        mvc.perform(get("/api/products/" + created.id()).header("Authorization", operatorToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        assertTrue(service.findProducts(0, 100).content().stream().anyMatch(p -> p.id().equals(created.id())));
    }

    @Test
    void repeatedPutAndReactivationPreserveProductIdentity() throws Exception {
        ProductResponse created = create("REACTIVATE-001");
        String url = "/api/products/" + created.id();
        String body = "{\"name\":\"Mismo producto\",\"price\":50.25,\"active\":false}";
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(put(url).header("Authorization", adminToken).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(created.id()))
                    .andExpect(jsonPath("$.active").value(false));
        }
        mvc.perform(put(url).header("Authorization", adminToken).contentType(MediaType.APPLICATION_JSON)
                        .content(body.replace("false", "true")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true));
        entityManager.flush();
        entityManager.clear();
        assertTrue(service.findProductById(created.id()).active());
    }

    @Test
    void invalidEditsShouldReturn400WithoutChangingProduct() throws Exception {
        ProductResponse created = create("INVALID-EDIT-001");
        for (String body : new String[]{
                "{\"name\":\" \",\"price\":10,\"active\":true}",
                "{\"price\":10,\"active\":true}",
                "{\"name\":\"Nombre\",\"active\":true}",
                "{\"name\":\"Nombre\",\"price\":0,\"active\":true}",
                "{\"name\":\"Nombre\",\"price\":-1,\"active\":true}",
                "{\"name\":\"Nombre\",\"price\":1.001,\"active\":true}",
                "{\"name\":\"Nombre\",\"price\":10}",
                "{\"name\":\"Nombre\",\"price\":10,\"active\":null}",
                "{\"name\":\"" + "x".repeat(256) + "\",\"price\":10,\"active\":true}"}) {
            mvc.perform(put("/api/products/" + created.id()).header("Authorization", adminToken)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        entityManager.flush();
        entityManager.clear();
        ProductResponse after = service.findProductById(created.id());
        assertEquals(created.name(), after.name());
        assertEquals(0, created.price().compareTo(after.price()));
        assertTrue(after.active());
    }

    @Test
    void editShouldRequireAdminAndExistingProduct() throws Exception {
        ProductResponse created = create("PERMISSIONS-EDIT-001");
        String body = "{\"name\":\"Cambio no permitido\",\"price\":10,\"active\":false}";
        String url = "/api/products/" + created.id();
        mvc.perform(put(url).header("Authorization", operatorToken).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(put(url).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(put("/api/products/-1").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("product-not-found"));
        assertEquals(created.name(), service.findProductById(created.id()).name());
        assertTrue(service.findProductById(created.id()).active());
    }

}
