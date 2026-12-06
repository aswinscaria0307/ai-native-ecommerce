package com.ainative.ecommerce.support;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Base class for integration tests (plan.md → Testing Approach; tasks.md T020).
 *
 * <ul>
 *   <li>One PostgreSQL 16 Testcontainer, started once and shared by every subclass. The
 *       datasource and Flyway connect to it through {@link ServiceConnection}, so the
 *       {@code DB_*} environment variables aren't needed in tests.</li>
 *   <li>{@link MockMvc} for API calls through the full filter chain, including security.</li>
 *   <li>A {@link MutableClock}, which replaces the application {@code Clock}.</li>
 *   <li>Every table except Flyway's history is emptied before each test.</li>
 * </ul>
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresIntegrationTest.TestClockConfiguration.class, AuthFixtures.class})
public abstract class PostgresIntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"));

    static {
        // Started once per JVM and stopped by Testcontainers when the JVM exits.
        POSTGRES.start();
    }

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected MutableClock clock;

    @Autowired
    protected AuthFixtures fixtures;

    @BeforeEach
    void resetState() {
        clock.reset();
        List<String> tables = jdbcTemplate.queryForList(
                "SELECT quote_ident(tablename) FROM pg_tables "
                        + "WHERE schemaname = 'public' AND tablename <> 'flyway_schema_history'",
                String.class);
        if (!tables.isEmpty()) {
            jdbcTemplate.execute("TRUNCATE TABLE " + String.join(", ", tables) + " RESTART IDENTITY CASCADE");
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class TestClockConfiguration {

        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }
    }
}
