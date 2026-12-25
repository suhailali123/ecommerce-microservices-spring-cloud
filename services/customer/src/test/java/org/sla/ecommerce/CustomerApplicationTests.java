package org.sla.ecommerce;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;
import org.springframework.boot.test.context.SpringBootTest;

@Import(CustomerTestSecurityConfig.class)
@SpringBootTest(properties = {
        "spring.cloud.config.enabled=false",
        "spring.config.import=optional:",
        "eureka.client.enabled=false",
        "management.tracing.enabled=false",
        "spring.mongodb.auto-index-creation=false",
        "spring.mongodb.uri=mongodb://127.0.0.1:1/customer_test?serverSelectionTimeoutMS=500",
        "spring.data.mongodb.auto-index-creation=false",
        "spring.data.mongodb.uri=mongodb://127.0.0.1:1/customer_test?serverSelectionTimeoutMS=500"
})
class CustomerApplicationTests {

	@Test
	void contextLoads() {
	}

}
