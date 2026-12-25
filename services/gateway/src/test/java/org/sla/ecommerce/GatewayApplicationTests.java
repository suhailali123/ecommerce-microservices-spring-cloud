package org.sla.ecommerce;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;
import org.springframework.boot.test.context.SpringBootTest;

@Import(GatewayTestSecurityConfig.class)
@SpringBootTest(properties = {
        "spring.cloud.config.enabled=false",
        "spring.config.import=optional:",
        "eureka.client.enabled=false",
        "management.tracing.enabled=false"
})
class GatewayApplicationTests {

	@Test
	void contextLoads() {
	}

}
