package org.sla.ecommerce.product;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.sla.ecommerce.ProductTestSecurityConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@Testcontainers
@AutoConfigureMockMvc
@Import(ProductTestSecurityConfig.class)
@SpringBootTest(properties = {
        "spring.cloud.config.enabled=false",
        "spring.config.import=optional:",
        "eureka.client.enabled=false",
        "management.tracing.enabled=false",
        "spring.jpa.hibernate.ddl-auto=validate"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ProductReliabilityIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private ProductService service;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private StockReservationRepository reservationRepository;
    @Autowired
    private StockReleaseRepository releaseRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void cleanDatabase() {
        releaseRepository.deleteAll();
        reservationRepository.deleteAll();
        productRepository.deleteAll();
    }

    @Test
    void flywayV1ThroughV4RunAndNonNegativeConstraintRejectsNegativeQuantity() {
        List<String> versions = jdbcTemplate.queryForList(
                "SELECT version FROM flyway_schema_history WHERE success = true ORDER BY installed_rank",
                String.class
        );
        assertThat(versions).containsExactly("1", "2", "3", "4");

        Product product = createProduct(2);
        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE product SET available_quantity = -1 WHERE id = ?",
                product.getId()
        )).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void repeatedPurchaseReferenceReturnsStoredResultWithoutSecondDecrement() {
        Product product = createProduct(5);
        String reference = reference();
        List<ProductPurchaseRequest> request = List.of(new ProductPurchaseRequest(product.getId(), 2));

        List<ProductPurchaseResponse> first = service.purchaseProducts(request, reference);
        List<ProductPurchaseResponse> second = service.purchaseProducts(request, reference);

        assertThat(second).isEqualTo(first);
        assertThat(productRepository.findById(product.getId()).orElseThrow().getAvailableQuantity()).isEqualTo(3);
    }

    @Test
    void concurrentPurchasesOfLastUnitHaveExactlyOneWinner() {
        Product product = createProduct(1);
        List<CompletableFuture<Boolean>> calls = java.util.stream.IntStream.range(0, 20)
                .mapToObj(index -> CompletableFuture.supplyAsync(() -> {
                    try {
                        service.purchaseProducts(
                                List.of(new ProductPurchaseRequest(product.getId(), 1)),
                                reference()
                        );
                        return true;
                    } catch (org.sla.ecommerce.exception.ProductPurchaseException ex) {
                        return false;
                    }
                }))
                .toList();

        List<Boolean> results = calls.stream().map(CompletableFuture::join).toList();

        assertThat(results.stream().filter(Boolean::booleanValue).count()).isEqualTo(1);
        assertThat(results.stream().filter(result -> !result).count()).isEqualTo(19);
        assertThat(productRepository.findById(product.getId()).orElseThrow().getAvailableQuantity()).isZero();
    }

    @Test
    void releaseRestoresStockOnceUnknownReleaseIsNoOpAndMismatchedItemsAreRejected() {
        Product product = createProduct(4);
        String reference = reference();
        service.purchaseProducts(
                List.of(new ProductPurchaseRequest(product.getId(), 3)),
                reference
        );

        ProductReleaseRequest release = new ProductReleaseRequest(
                reference,
                List.of(new ProductPurchaseRequest(product.getId(), 3))
        );
        service.releaseProducts(release);
        service.releaseProducts(release);
        assertThat(productRepository.findById(product.getId()).orElseThrow().getAvailableQuantity()).isEqualTo(4);

        service.releaseProducts(new ProductReleaseRequest(
                reference(),
                List.of(new ProductPurchaseRequest(product.getId(), 2))
        ));
        assertThat(productRepository.findById(product.getId()).orElseThrow().getAvailableQuantity()).isEqualTo(4);

        assertThatThrownBy(() -> service.releaseProducts(new ProductReleaseRequest(
                reference,
                List.of(new ProductPurchaseRequest(product.getId(), 2))
        ))).isInstanceOf(org.sla.ecommerce.exception.ProductPurchaseException.class);
        assertThat(productRepository.findById(product.getId()).orElseThrow().getAvailableQuantity()).isEqualTo(4);
    }

    @Test
    void releaseRequiresStockReleaseRoleAndPurchaseRequiresUserRole() throws Exception {
        Product product = createProduct(3);
        String releaseBody = objectMapper.writeValueAsString(new ProductReleaseRequest(
                reference(),
                List.of(new ProductPurchaseRequest(product.getId(), 1))
        ));

        assertThat(mockMvc.perform(post("/api/v1/products/release")
                        .contentType("application/json")
                        .content(releaseBody))
                .andReturn().getResponse().getStatus()).isEqualTo(401);
        assertThat(releaseStatus(releaseBody, "ROLE_USER")).isEqualTo(403);
        assertThat(releaseStatus(releaseBody, "ROLE_ADMIN")).isEqualTo(403);
        assertThat(releaseStatus(releaseBody, "ROLE_STOCK_RELEASE")).isEqualTo(200);

        String purchaseBody = objectMapper.writeValueAsString(
                List.of(new ProductPurchaseRequest(product.getId(), 1))
        );
        assertThat(mockMvc.perform(post("/api/v1/products/purchase")
                        .param("reference", reference())
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .contentType("application/json")
                        .content(purchaseBody))
                .andReturn().getResponse().getStatus()).isEqualTo(200);
    }

    private int releaseStatus(String body, String authority) throws Exception {
        return mockMvc.perform(post("/api/v1/products/release")
                        .with(jwt().authorities(new SimpleGrantedAuthority(authority)))
                        .contentType("application/json")
                        .content(body))
                .andReturn().getResponse().getStatus();
    }

    private Product createProduct(double quantity) {
        return productRepository.saveAndFlush(Product.builder()
                .name("test-" + UUID.randomUUID())
                .description("test")
                .availableQuantity(quantity)
                .price(BigDecimal.TEN)
                .build());
    }

    private static String reference() {
        return "ORD-IT-" + UUID.randomUUID();
    }
}
