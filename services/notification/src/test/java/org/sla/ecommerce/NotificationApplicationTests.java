package org.sla.ecommerce;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
		"spring.cloud.config.enabled=false",
		"spring.config.import=optional:",
		"eureka.client.enabled=false",
		"management.tracing.enabled=false",
		"spring.kafka.listener.auto-startup=false",
		"spring.data.mongodb.auto-index-creation=false",
		"spring.data.mongodb.uri=mongodb://localhost:27017/notification_test",
		"spring.mail.host=localhost"
})
class NotificationApplicationTests {

	@Test
	void contextLoads() {
	}

}
