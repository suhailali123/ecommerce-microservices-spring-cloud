package org.sla.ecommerce.compensation;

import org.junit.jupiter.api.Test;
import org.sla.ecommerce.product.PurchaseRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.containers.PostgreSQLContainer;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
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
class CompensationTaskTransactionIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    private CompensationTaskService compensationTaskService;
    @Autowired
    private CompensationTaskRepository repository;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @MockitoBean
    private KafkaAdmin kafkaAdmin;

    @Test
    void compensationTaskSurvivesRollbackOfCallingTransaction() {
        TransactionTemplate outerTransaction = new TransactionTemplate(transactionManager);
        outerTransaction.executeWithoutResult(status -> {
            compensationTaskService.enqueue("ORD-ROLLBACK", List.of(new PurchaseRequest(4, 3)));
            status.setRollbackOnly();
        });

        assertThat(repository.findById("ORD-ROLLBACK"))
                .isPresent()
                .get()
                .extracting(CompensationTask::getStatus)
                .isEqualTo(CompensationTaskStatus.PENDING);
    }
}
