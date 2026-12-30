package com.facupompa.pellet.web.controller;

import com.facupompa.pellet.domain.dto.*;
import com.facupompa.pellet.domain.model.*;
import com.facupompa.pellet.domain.service.*;
import com.facupompa.pellet.persistence.entity.UserEntity;
import com.facupompa.pellet.persistence.repository.*;
import com.facupompa.pellet.web.security.JsonWebTokenUtils;
import com.jayway.jsonpath.JsonPath;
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

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@Transactional
class StockHttpIntegrationTest {
    @Autowired private WebApplicationContext context;
    @Autowired private ProductService products;
    @Autowired private CustomerService customers;
    @Autowired private SaleService sales;
    @Autowired private StockService stock;
    @Autowired private StockMovementRepository movements;
    @Autowired private UserRepository users;
    @Autowired private JsonWebTokenUtils jwt;
    @Autowired private EntityManager entityManager;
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
    @Test
    void historyIsPaginatedOrderedByIdAndContainsOnlyRequestedProductWithoutMutatingStock() throws Exception {
        StockMovementResponse first = stock.registerMovement(id,
                new CreateStockMovementRequest(StockMovementType.INITIAL_LOAD, BigDecimal.TEN, "Inicio"), adminName);
        StockMovementResponse second = stock.registerMovement(id,
                new CreateStockMovementRequest(StockMovementType.ENTRY, BigDecimal.valueOf(5), "Entrada"), adminName);
        StockMovementResponse third = stock.registerMovement(id,
                new CreateStockMovementRequest(StockMovementType.ADJUSTMENT_OUT, BigDecimal.valueOf(2), "Rotura"), adminName);
        Long otherId = products.createProduct(new CreateProductRequest("OTHER-" + UUID.randomUUID(), "Otro", BigDecimal.TEN), adminName).id();
        stock.registerMovement(otherId, new CreateStockMovementRequest(StockMovementType.ENTRY, BigDecimal.ONE, "Otro producto"), adminName);
        // Misma fecha: el orden estable depende de id, no de diferencias de reloj.
        entityManager.flush();
        entityManager.createNativeQuery("UPDATE stock_movements SET registered_at = '2026-12-10T12:00:00Z' WHERE product_id = :id")
                .setParameter("id", id).executeUpdate();
        entityManager.clear();
        mvc.perform(get(url + "/stock-movements").param("page", "0").param("size", "2")
                        .header("Authorization", operator))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].id").value(first.id()))
                .andExpect(jsonPath("$.content[1].id").value(second.id()))
                .andExpect(jsonPath("$.content[0].productId").value(id))
                .andExpect(jsonPath("$.content[0].registeredBy").value(adminName))
                .andExpect(jsonPath("$.content[0].registeredAt").value("2026-12-10T12:00:00Z"))
                .andExpect(jsonPath("$.content[0].type").value("INITIAL_LOAD"))
                .andExpect(jsonPath("$.content[0].quantity").value(10))
                .andExpect(jsonPath("$.content[0].reason").value("Inicio"))
                .andExpect(jsonPath("$.content[0].previousStock").value(0))
                .andExpect(jsonPath("$.content[0].resultingStock").value(10))
                .andExpect(jsonPath("$.page").value(0)).andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3)).andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.last").value(false));
        mvc.perform(get(url + "/stock-movements").param("page", "1").param("size", "2")
                        .header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(third.id()))
                .andExpect(jsonPath("$.content[0].previousStock").value(15))
                .andExpect(jsonPath("$.content[0].resultingStock").value(13))
                .andExpect(jsonPath("$.last").value(true));
        assertEquals(13, stock.findProductStock(id).stockQuantity());
        assertEquals(3, movements.countByProductId(id));
    }

    @Test
    void emptyHistoryAndDefaultPaginationAreAvailableForExistingProduct() throws Exception {
        mvc.perform(get(url + "/stock-movements").header("Authorization", operator))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.page").value(0)).andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(0)).andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.last").value(true));
        assertEquals(0, stock.findProductStock(id).stockQuantity());
    }

    @Test
    void outOfRangeAndExtremeHistoryPagesAreEmptyWithPreservedTotals() throws Exception {
        postMovement("ENTRY", "2", 201, null);
        for (String page : new String[]{"999", "2147483647"}) {
            mvc.perform(get(url + "/stock-movements").param("page", page).param("size", "100")
                            .header("Authorization", admin))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty())
                    .andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.totalPages").value(1))
                    .andExpect(jsonPath("$.page").value(Integer.parseInt(page)))
                    .andExpect(jsonPath("$.last").value(true));
        }
    }

    @Test
    void invalidHistoryParametersReturn400AndMissingProduct404() throws Exception {
        for (String query : new String[]{"page=-1", "size=0", "size=101"}) {
            mvc.perform(get(url + "/stock-movements?" + query).header("Authorization", admin))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("invalid-pagination"));
        }
        mvc.perform(get(url + "/stock-movements?page=hola").header("Authorization", admin))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/products/-1/stock-movements").header("Authorization", admin))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("product-not-found"));
        mvc.perform(get(url + "/stock-movements?size=1").header("Authorization", admin)).andExpect(status().isOk());
    }

    @Test
    void inactiveHistoryIsReadableByBothRolesAndStillRequiresAuthentication() throws Exception {
        postMovement("ENTRY", "1", 201, null);
        products.updateProduct(id, new UpdateProductRequest("Inactivo", BigDecimal.TEN, false));
        for (String token : new String[]{admin, operator}) {
            mvc.perform(get(url + "/stock-movements").header("Authorization", token))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        }
        mvc.perform(get(url + "/stock-movements")).andExpect(status().isUnauthorized());
        mvc.perform(get(url + "/stock-movements").header("Authorization", "Bearer invalid"))
                .andExpect(status().isUnauthorized());
        assertEquals(1, stock.findProductStock(id).stockQuantity());
    }


    private ResultActions sell(String token, String key, String body) throws Exception {
        var request = post("/api/sales").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) request.header("Idempotency-Key", key);
        return mvc.perform(request);
    }

    private String cashSale(int quantity) {
        return """
                {"paymentMethod":"CASH","items":[{"productId":%d,"quantity":%d}]}
                """.formatted(id, quantity);
    }

    @Test
    void saleRequiresValidKey() throws Exception {
        postMovement("ENTRY", "10", 201, null);
        sell(operator, null, cashSale(2)).andExpect(status().isBadRequest());
        sell(operator, "1-2-3-4-5", cashSale(2)).andExpect(status().isBadRequest());
        assertEquals(10, stock.findProductStock(id).stockQuantity());
    }

    @Test
    void retryReturnsHistoricalCashSaleEvenAfterPriceChangeAndDeactivation() throws Exception {
        postMovement("ENTRY", "10", 201, null);
        String key = UUID.randomUUID().toString();
        String original = sell(operator, key, cashSale(2)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        products.updateProduct(id, new UpdateProductRequest("Nuevo nombre", new BigDecimal("25"), false));
        entityManager.flush();
        entityManager.clear();
        sell(operator, key, cashSale(2)).andExpect(status().isCreated()).andExpect(content().string(original));
        assertEquals(8, stock.findProductStock(id).stockQuantity());
        assertEquals(2, movements.countByProductId(id));
    }

    @Test
    void differentKeyAllowsNewSaleButReusingKeyRequiresSameActorAndDetails() throws Exception {
        postMovement("ENTRY", "10", 201, null);
        String key = UUID.randomUUID().toString();
        sell(operator, key, cashSale(2)).andExpect(status().isCreated());
        sell(operator, key, cashSale(3)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("idempotency-key-conflict"));
        sell(operator, key, cashSale(2).replace("CASH", "CARD")).andExpect(status().isConflict());
        sell(admin, key, cashSale(2)).andExpect(status().isConflict());
        sell(operator, UUID.randomUUID().toString(), cashSale(2)).andExpect(status().isCreated());
        assertEquals(6, stock.findProductStock(id).stockQuantity());
        assertEquals(3, movements.countByProductId(id));
    }

    @Test
    void onAccountRetryIgnoresLineOrderButChecksCustomerAndRequestedDueDate() throws Exception {
        postMovement("ENTRY", "10", 201, null);
        long other = products.createProduct(new CreateProductRequest("OT-" + UUID.randomUUID(),
                "Otro", BigDecimal.ONE), adminName).id();
        stock.registerMovement(other, new CreateStockMovementRequest(StockMovementType.ENTRY,
                BigDecimal.ONE, "Prueba"), adminName);
        long customer = customers.createCustomer(new CreateCustomerRequest("Cliente reenvío")).id();
        long another = customers.createCustomer(new CreateCustomerRequest("Otro cliente")).id();
        String key = UUID.randomUUID().toString();
        String body = """
                {"customerId":%d,"items":[{"productId":%d,"quantity":1},{"productId":%d,"quantity":1}]}
                """;
        String original = sell(operator, key, body.formatted(customer, id, other)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.debtId").isNumber()).andReturn().getResponse().getContentAsString();
        entityManager.flush();
        entityManager.clear();
        sell(operator, key, body.formatted(customer, other, id)).andExpect(status().isCreated())
                .andExpect(content().string(original));
        sell(operator, key, body.formatted(another, id, other)).andExpect(status().isConflict());
        String due = JsonPath.read(original, "$.dueDate");
        sell(operator, key, body.formatted(customer, id, other)
                .replace("\"items\"", "\"dueDate\":\"" + due + "\",\"items\"")).andExpect(status().isConflict());
        assertEquals(9, stock.findProductStock(id).stockQuantity());
        assertEquals(0, stock.findProductStock(other).stockQuantity());
        assertEquals(2, movements.countByProductId(other));
    }

    @Test
    void operatorCanSellAndReadHistoricalPriceAndLinkedStockMovement() throws Exception {
        postMovement("ENTRY", "10", 201, null);
        mvc.perform(post("/api/sales").header("Authorization", operator)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"paymentMethod":"CASH","items":[{"productId":%d,"quantity":2}]}
                                """.formatted(id)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.total").value(20))
                .andExpect(jsonPath("$.items[0].unitPrice").value(10));
        var movement = stock.findMovementsByProductId(id, 0, 20).content().getLast();
        assertEquals(StockMovementType.SALE, movement.type());
        assertNotNull(movement.saleId());
        assertEquals(8, movement.resultingStock());

        products.updateProduct(id, new UpdateProductRequest("Nuevo nombre", new BigDecimal("25"), true));
        entityManager.flush();
        entityManager.clear();
        mvc.perform(get("/api/sales/" + movement.saleId()).header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(20))
                .andExpect(jsonPath("$.items[0].productName").value("Producto stock"))
                .andExpect(jsonPath("$.items[0].unitPrice").value(10));
        mvc.perform(get("/api/sales/" + movement.saleId())).andExpect(status().isUnauthorized());
    }

    @Test
    void saleRejectsFractionalAndRepeatedProducts() throws Exception {
        for (String items : new String[]{
                """
                [{"productId":%d,"quantity":2.5}]
                """.formatted(id),
                """
                [{"productId":%d,"quantity":1},{"productId":%d,"quantity":1}]
                """.formatted(id, id)}) {
            mvc.perform(post("/api/sales").header("Authorization", operator)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"paymentMethod":"CASH","items":%s}
                                    """.formatted(items)))
                    .andExpect(status().isBadRequest());
        }
        assertFalse(movements.existsByProductId(id));
    }

    @Test
    void onAccountSaleCreatesDebtAndLaterPaymentLeavesStockUnchanged() throws Exception {
        postMovement("ENTRY", "10", 201, null);
        long customerId = customers.createCustomer(new CreateCustomerRequest("Mayorista de prueba")).id();
        String response = mvc.perform(post("/api/sales").header("Authorization", operator)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":%d,"dueDate":"2027-01-15","items":[{"productId":%d,"quantity":2}]}
                                """.formatted(customerId, id)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customerId").value(customerId))
                .andExpect(jsonPath("$.paymentMethod").doesNotExist())
                .andExpect(jsonPath("$.dueDate").value("2027-01-15"))
                .andExpect(jsonPath("$.total").value(20))
                .andReturn().getResponse().getContentAsString();
        long saleId = ((Number) JsonPath.read(response, "$.id")).longValue();
        long debtId = ((Number) JsonPath.read(response, "$.debtId")).longValue();
        entityManager.flush();
        entityManager.clear();
        mvc.perform(get("/api/sales/" + saleId).header("Authorization", operator))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.debtId").value(debtId));
        mvc.perform(post("/api/payments").header("Authorization", operator)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"debtId":%d,"amount":5,"paymentMethod":"CASH"}
                                """.formatted(debtId)))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/customers/" + customerId + "/balance").header("Authorization", operator))
                .andExpect(status().isOk()).andExpect(jsonPath("$.remainingBalance").value(15));
        assertEquals(8, stock.findProductStock(id).stockQuantity());
        assertEquals(2, movements.countByProductId(id));
    }

    @Test
    void saleRejectsAmbiguousPaymentAndMissingCustomer() throws Exception {
        for (String fields : new String[]{"", "\"customerId\":1,\"paymentMethod\":\"CASH\",",
                "\"paymentMethod\":\"CASH\",\"dueDate\":\"2027-01-15\","}) {
            mvc.perform(post("/api/sales").header("Authorization", operator)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{%s\"items\":[{\"productId\":%d,\"quantity\":1}]}".formatted(fields, id)))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post("/api/sales").header("Authorization", operator)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":9223372036854775807,"items":[{"productId":%d,"quantity":1}]}
                                """.formatted(id)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("customer-not-found"));
        assertFalse(movements.existsByProductId(id));
    }

    @Test
    void customerSalesAreFilteredAndPaginatedWithStableOrder() throws Exception {
        postMovement("ENTRY", "10", 201, null);
        long customerId = customers.createCustomer(new CreateCustomerRequest("Mayorista")).id();
        long otherId = customers.createCustomer(new CreateCustomerRequest("Otro mayorista")).id();
        var items = java.util.List.of(new CreateSaleRequest.Item(id, BigDecimal.ONE));
        var due = java.time.LocalDate.of(2027, 1, 15);
        var first = sales.registerSale(new CreateSaleRequest(null, customerId, due, items), adminName, UUID.randomUUID());
        var second = sales.registerSale(new CreateSaleRequest(null, customerId, due, items), adminName, UUID.randomUUID());
        sales.registerSale(new CreateSaleRequest(null, otherId, due, items), adminName, UUID.randomUUID());
        sales.registerSale(new CreateSaleRequest(PaymentMethod.CASH, items), adminName, UUID.randomUUID());
        entityManager.flush();
        entityManager.createNativeQuery("UPDATE sales SET registered_at = :date WHERE id IN (:first, :second)")
                .setParameter("date", java.time.Instant.parse("2026-12-17T12:00:00Z"))
                .setParameter("first", first.id()).setParameter("second", second.id()).executeUpdate();
        entityManager.clear();

        String path = "/api/customers/" + customerId + "/sales";
        mvc.perform(get(path).param("size", "1").header("Authorization", operator))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(second.id()))
                .andExpect(jsonPath("$.content[0].debtId").value(second.debtId()))
                .andExpect(jsonPath("$.content[0].total").value(10))
                .andExpect(jsonPath("$.content[0].dueDate").value("2027-01-15"))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.last").value(false));
        mvc.perform(get(path).param("page", "1").param("size", "1").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(first.id()))
                .andExpect(jsonPath("$.last").value(true));
        mvc.perform(get(path).param("page", "2147483647").header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void customerSalesDistinguishEmptyHistoryFromMissingCustomer() throws Exception {
        long customerId = customers.createCustomer(new CreateCustomerRequest("Sin ventas")).id();
        String path = "/api/customers/" + customerId + "/sales";
        mvc.perform(get(path).header("Authorization", operator))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.size").value(20)).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get(path).param("size", "101").header("Authorization", admin))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("invalid-pagination"));
        mvc.perform(get("/api/customers/-1/sales").header("Authorization", admin))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("customer-not-found"));
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
    }

    @Test
    void accountMovementsShowOneSaleChargeAndPreserveCancelledPayment() throws Exception {
        postMovement("ENTRY", "10", 201, null);
        long customerId = customers.createCustomer(new CreateCustomerRequest("Cuenta corriente")).id();
        long otherId = customers.createCustomer(new CreateCustomerRequest("Otra cuenta")).id();
        var items = java.util.List.of(new CreateSaleRequest.Item(id, BigDecimal.valueOf(2)));
        var sale = sales.registerSale(new CreateSaleRequest(null, customerId, null, items), adminName, UUID.randomUUID());
        sales.registerSale(new CreateSaleRequest(null, otherId, null, items), adminName, UUID.randomUUID());

        String payment = mvc.perform(post("/api/payments").header("Authorization", operator)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"debtId":%d,"amount":5,"paymentMethod":"CASH"}
                                """.formatted(sale.debtId())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Number paymentId = JsonPath.read(payment, "$.id");
        mvc.perform(post("/api/payments/" + paymentId + "/cancel").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"reason":"Cobro duplicado"}
                                """))
                .andExpect(status().isOk());

        entityManager.flush();
        String path = "/api/customers/" + customerId + "/account-movements";
        mvc.perform(get(path).param("size", "2").header("Authorization", operator))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].type").value("PAYMENT_CANCELLATION"))
                .andExpect(jsonPath("$.content[0].amount").value(5))
                .andExpect(jsonPath("$.content[0].paymentId").value(paymentId.intValue()))
                .andExpect(jsonPath("$.content[1].type").value("PAYMENT"))
                .andExpect(jsonPath("$.content[1].amount").value(-5));
        mvc.perform(get(path).param("page", "1").param("size", "2").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].type").value("CHARGE"))
                .andExpect(jsonPath("$.content[0].amount").value(20))
                .andExpect(jsonPath("$.content[0].saleId").value(sale.id()))
                .andExpect(jsonPath("$.last").value(true));
        mvc.perform(get("/api/customers/" + customerId + "/balance").header("Authorization", operator))
                .andExpect(status().isOk()).andExpect(jsonPath("$.remainingBalance").value(20));
        assertEquals(6, stock.findProductStock(id).stockQuantity());
    }

    @Test
    void accountMovementsHandleHistoricalDebtAndValidateQuery() throws Exception {
        long customerId = customers.createCustomer(new CreateCustomerRequest("Cuenta histórica")).id();
        entityManager.flush();
        String path = "/api/customers/" + customerId + "/account-movements";
        mvc.perform(get(path).header("Authorization", operator))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        entityManager.createNativeQuery("""
                INSERT INTO debts(customer_id, description, original_amount, due_date, registered_at)
                VALUES (:customer, 'Deuda anterior', 25, CURRENT_DATE, NULL)
                """).setParameter("customer", customerId).executeUpdate();
        mvc.perform(get(path).header("Authorization", operator))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].type").value("CHARGE"))
                .andExpect(jsonPath("$.content[0].occurredAt").doesNotExist())
                .andExpect(jsonPath("$.content[0].amount").value(25));
        mvc.perform(get(path).param("size", "101").header("Authorization", admin))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/customers/-1/account-movements").header("Authorization", admin))
                .andExpect(status().isNotFound());
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
    }
}
