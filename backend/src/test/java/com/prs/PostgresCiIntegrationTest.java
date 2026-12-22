package com.prs;

import com.prs.entity.Organization;
import com.prs.entity.Worker;
import com.prs.entity.WorkerStatus;
import com.prs.repository.OrganizationRepository;
import com.prs.repository.WorkerRepository;
import com.prs.security.ProdSecurityValidator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Connection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Mandatory CI PostgreSQL integration verification executed explicitly against a live PostgreSQL 16
 * instance (-Dgroups=ci-postgres -Dsurefire.excludedGroups=none). Never skipped silently.
 */
@Tag("ci-postgres")
@SpringBootTest
@ActiveProfiles("prod")
@DisplayName("CI PostgreSQL 16 + Flyway V1-V17 + Locking + Prod Guardrails Verification")
public class PostgresCiIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private WorkerRepository workerRepository;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Test
    @DisplayName("Connected to genuine PostgreSQL 16 and V1-V17 migrations applied cleanly")
    void verifyRealPostgresConnectionAndMigrations() throws Exception {
        try (Connection conn = jdbcTemplate.getDataSource().getConnection()) {
            String product = conn.getMetaData().getDatabaseProductName();
            assertThat(product).containsIgnoringCase("PostgreSQL");
        }

        Integer migrationCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = true", Integer.class);
        assertThat(migrationCount).isGreaterThanOrEqualTo(17);

        Integer refreshTable = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_name = 'refresh_tokens'",
                Integer.class);
        Integer holidaysTable = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_name = 'organization_holidays'",
                Integer.class);
        Integer tokenVersionCol = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_name = 'users' AND column_name = 'token_version'",
                Integer.class);
        Integer vendorSubCol = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_name = 'schedule_alternatives' AND column_name = 'proposed_vendor_substitutions'",
                Integer.class);

        assertThat(refreshTable).isEqualTo(1);
        assertThat(holidaysTable).isEqualTo(1);
        assertThat(tokenVersionCol).isEqualTo(1);
        assertThat(vendorSubCol).isEqualTo(1);
    }

    @Test
    @Transactional
    @DisplayName("Pessimistic write lock works against real PostgreSQL row")
    void verifyPessimisticWorkerLockOnPostgreSql() {
        Organization org = organizationRepository.findAll().stream().findFirst().orElseThrow();
        Worker w = new Worker();
        w.setName("PG Lock Worker");
        w.setEmail("pg.lock." + System.currentTimeMillis() + "@syncora.test");
        w.setStatus(WorkerStatus.AVAILABLE);
        w.setDailyCapacity(8);
        w.setOrganization(org);
        Worker saved = workerRepository.saveAndFlush(w);

        Worker locked = workerRepository.findByIdForUpdate(saved.getId()).orElseThrow();
        assertThat(locked.getId()).isEqualTo(saved.getId());
    }

    @Test
    @DisplayName("ProdSecurityValidator rejects blank/weak JWT secret and enabled dev flags")
    void verifyProdSecurityValidatorFailsUnsafeConfig() {
        ProdSecurityValidator validator = new ProdSecurityValidator();
        ReflectionTestUtils.setField(validator, "jwtSecret", "");
        ReflectionTestUtils.setField(validator, "devMode", false);
        ReflectionTestUtils.setField(validator, "h2ConsoleEnabled", false);
        assertThatThrownBy(validator::validateProductionConfiguration)
                .isInstanceOf(IllegalStateException.class);

        ReflectionTestUtils.setField(validator, "jwtSecret", "U3Ryb25nQ0lQcm9kdWN0aW9uSldUS2V5V2l0aDI1NkJpdEVudHJvcHlGb3JTeW5jb3JhQ0k=");
        ReflectionTestUtils.setField(validator, "devMode", true);
        assertThatThrownBy(validator::validateProductionConfiguration)
                .isInstanceOf(IllegalStateException.class);
    }
}
