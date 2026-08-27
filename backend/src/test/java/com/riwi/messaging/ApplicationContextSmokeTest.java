package com.riwi.messaging;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@Import(ApplicationContextSmokeTest.TestProperties.class)
class ApplicationContextSmokeTest extends AbstractIntegrationTest {

    @Autowired
    private JdbcClient jdbcClient;

    @Test
    void startsAgainstMigratedDatabase() {
        Integer migrationRows = jdbcClient.sql(
                        "SELECT count(*) FROM flyway_schema_history WHERE success = true")
                .query(Integer.class)
                .single();

        assertEquals(11, migrationRows);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class TestProperties {
    }
}