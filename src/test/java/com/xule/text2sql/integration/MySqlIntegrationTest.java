package com.xule.text2sql.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;

import com.xule.text2sql.config.Text2SqlProperties;
import com.xule.text2sql.guard.GuardResult;
import com.xule.text2sql.guard.SqlGuard;
import com.xule.text2sql.query.QueryResult;
import com.xule.text2sql.query.QueryService;
import com.xule.text2sql.schema.SchemaService;

/**
 * Runs against a real MySQL 8 container when Docker is available. The class is
 * skipped automatically on machines without Docker (e.g. this project's
 * original sandbox), and runs in GitHub Actions ubuntu-latest.
 *
 * It validates the SQL files, the read-only grant, and the real query path
 * through SqlGuard + QueryService + SchemaService.
 */
@Testcontainers(disabledWithoutDocker = true)
class MySqlIntegrationTest {

    private static final String TEST_DB = "analytics_demo";
    private static final String TEST_READONLY_PASSWORD = "readonly_test";

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.37")
            .withDatabaseName(TEST_DB)
            .withUsername("test")
            .withPassword("test")
            .withCopyFileToContainer(MountableFile.forHostPath(Path.of("db", "init.sql").toAbsolutePath()),
                    "/docker-entrypoint-initdb.d/01-init.sql")
            .withCopyFileToContainer(MountableFile.forHostPath(Path.of("db", "seed.sql").toAbsolutePath()),
                    "/docker-entrypoint-initdb.d/02-seed.sql")
            .withCopyFileToContainer(MountableFile.forClasspathResource("testcontainers/03-readonly-user.sql"),
                    "/docker-entrypoint-initdb.d/03-readonly-user.sql");

    private static JdbcTemplate readonlyJdbc;
    private static Text2SqlProperties properties;
    private static QueryService queryService;
    private static SqlGuard sqlGuard;

    @BeforeAll
    static void setUpJdbc() {
        String url = "jdbc:mysql://" + MYSQL.getHost() + ":" + MYSQL.getMappedPort(MySQLContainer.MYSQL_PORT)
                + "/" + TEST_DB
                + "?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai"
                + "&allowPublicKeyRetrieval=true&useSSL=false";
        DriverManagerDataSource dataSource = new DriverManagerDataSource(url, "analyst_ro", TEST_READONLY_PASSWORD);
        readonlyJdbc = new JdbcTemplate(dataSource);

        properties = new Text2SqlProperties();
        properties.setAllowedSchema(TEST_DB);
        queryService = new QueryService(readonlyJdbc, properties);
        sqlGuard = new SqlGuard(properties);
    }

    @Test
    void schemaAndSeedDataAreLoaded() {
        assertThat(count("customers")).isEqualTo(20);
        assertThat(count("products")).isEqualTo(20);
        assertThat(count("orders")).isEqualTo(100);
        assertThat(count("order_items")).isEqualTo(200);
        assertThat((int) readonlyJdbc.queryForObject(
                "SELECT COUNT(*) FROM orders WHERE status = 'PAID'", Integer.class)).isEqualTo(80);
    }

    @Test
    void readOnlyAccountCannotModifyData() {
        assertThatThrownBy(() -> readonlyJdbc.update("UPDATE orders SET status = 'CANCELLED' WHERE id = 1"))
                .isInstanceOf(DataAccessException.class);
        assertThat(count("orders")).isEqualTo(100);
    }

    @Test
    void schemaServiceReadsWhitelistedTablesFromInformationSchema() {
        SchemaService schemaService = new SchemaService(readonlyJdbc, properties);
        String schema = schemaService.describeSchema();

        assertThat(schema).contains("customers(", "products(", "orders(", "order_items(");
        assertThat(schema).contains("order_id", "unit_price", "customer_id");
    }

    @Test
    void guardedAggregateQueryRunsThroughRealQueryService() {
        GuardResult guard = sqlGuard.validate("SELECT COUNT(*) AS paid_orders FROM orders WHERE status = 'PAID'");
        assertThat(guard.allowed()).isTrue();

        QueryResult result = queryService.execute(guard.sql());

        assertThat(result.rows()).hasSize(1);
        assertThat(String.valueOf(result.rows().get(0).get("paid_orders"))).isEqualTo("80");
    }

    @Test
    void guardBlocksDangerousSqlBeforeTheDatabase() {
        assertThat(sqlGuard.validate("DELETE FROM orders").allowed()).isFalse();
        assertThat(sqlGuard.validate("SELECT * FROM orders; DROP TABLE orders").allowed()).isFalse();
        assertThat(count("orders")).isEqualTo(100);
    }

    private static int count(String table) {
        return readonlyJdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }
}
