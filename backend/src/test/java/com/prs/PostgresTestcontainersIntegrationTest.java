package com.prs;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies full Flyway V1-V17 migrations, PostgreSQL functional expression indexes (V14),
 * Hibernate schema validation (ddl-auto: validate), and persistence against real PostgreSQL 16.
 * Automatically skipped when Docker is unavailable locally, and executed in CI.
 */
@SpringBootTest(properties = {
        "spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.h2.console.enabled=false",
        "app.auth.dev-mode=false",
        "app.jwt.secret=U3Ryb25nVGVzdGNvbnRhaW5lcnNQb3N0Z3JlczE2SldUS2V5MzJCeXRlcw=="
})
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("PostgreSQL 16 Testcontainers + Flyway V1-V17 Migration Verification")
public class PostgresTestcontainersIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("All Flyway migrations (V1-V17) applied cleanly on PostgreSQL 16")
    void flywayMigrationsVerifiedAgainstPostgreSql() {
        Integer migrationCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = true", Integer.class);
        assertThat(migrationCount).isGreaterThanOrEqualTo(17);

        Integer refreshTableExists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_name = 'refresh_tokens'",
                Integer.class);
        assertThat(refreshTableExists).isEqualTo(1);
    }
}
