package com.example.weatherpersistence;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import java.io.IOException;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

class ActuatorHealthConfigurationTest {

    @Test
    void exposesPrivateHealthInfoAndReadinessWithDatabaseAndRabbitAvailability() throws IOException {
        Properties properties = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application.properties"));

        assertThat(properties.getProperty("management.endpoints.web.exposure.include")).isEqualTo("health,info");
        assertThat(properties.getProperty("management.endpoint.health.show-details")).isEqualTo("never");
        assertThat(properties.getProperty("management.endpoint.health.show-components")).isEqualTo("never");
        assertThat(properties.getProperty("management.endpoint.health.probes.enabled")).isEqualTo("true");
        assertThat(properties.getProperty("management.endpoint.health.probes.add-additional-paths")).isEqualTo("true");
        assertThat(properties.getProperty("management.endpoint.health.group.readiness.include"))
                .contains("readinessState", "db", "rabbit");
    }
}
