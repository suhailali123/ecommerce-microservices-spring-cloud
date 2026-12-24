package org.sla.discovery;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
        "spring.cloud.config.enabled=false",
        "spring.config.import=optional:",
        "management.tracing.enabled=false"
})
class DiscoveryApplicationTests {

    @Test
    void contextLoads() {
    }

}
