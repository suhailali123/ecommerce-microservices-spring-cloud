package org.sla.ecommerce.order;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.sla.ecommerce.customer.CustomerResponse;
import org.sla.ecommerce.product.PurchaseResponse;
import org.sla.ecommerce.resilience.DownstreamServices;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@AutoConfigureMockMvc
@Import(org.sla.ecommerce.OrderTestSecurityConfig.class)
@SpringBootTest(properties = {
        "spring.cloud.config.enabled=false",
        "spring.config.import=optional:",
        "eureka.client.enabled=false",
        "management.tracing.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "application.config.customer-url=http://localhost:9001",
        "application.config.product-url=http://localhost:9002/api/v1/products",
        "application.config.payment-url=http://localhost:9003/api/v1/payments",
        "spring.security.oauth2.client.registration.order-service-worker.client-secret=test-secret",
        "outbox.relay.fixed-delay-ms=3600000",
        "outbox.relay.initial-delay-ms=3600000",
        "compensation.retry.fixed-delay-ms=3600000",
        "compensation.retry.initial-delay-ms=3600000"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class OrderDuplicateReferenceIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private OrderRepository orderRepository;
    @MockitoBean
    private DownstreamServices downstream;
    @MockitoBean
    private KafkaAdmin kafkaAdmin;

    @BeforeEach
    void setUp() {
        orderRepository.deleteAll();
        when(downstream.findCustomer(anyString()))
                .thenReturn(java.util.Optional.of(new CustomerResponse(
                        "customer-1", "Test", "User", "test@example.com"
                )));
        when(downstream.purchaseProducts(anyString(), anyList()))
                .thenReturn(List.of(new PurchaseResponse(
                        9, "widget", "sample", BigDecimal.TEN, 1
                )));
        when(downstream.requestPayment(any(), anyString())).thenReturn(1);
    }

    @Test
    void concurrentRequestsWithSameReferenceReturnSameOrderIdAndPersistOneOrder() throws Exception {
        OrderRequest request = new OrderRequest(
                null,
                "ORD-CONCURRENT-IDEM",
                BigDecimal.TEN,
                PaymentMethod.CREDIT_CARD,
                "customer-1",
                List.of(new org.sla.ecommerce.product.PurchaseRequest(9, 1))
        );
        String body = objectMapper.writeValueAsString(request);

        CompletableFuture<String> first = CompletableFuture.supplyAsync(() -> submit(body));
        CompletableFuture<String> second = CompletableFuture.supplyAsync(() -> submit(body));

        assertThat(first.join()).isEqualTo(second.join());
        assertThat(orderRepository.count()).isEqualTo(1);
    }

    private String submit(String body) {
        try {
            return mockMvc.perform(post("/api/v1/orders")
                            .with(jwt())
                            .contentType("application/json")
                            .content(body))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
