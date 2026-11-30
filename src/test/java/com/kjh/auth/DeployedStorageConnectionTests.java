package com.kjh.auth;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "AUTH_STORAGE_CONNECTION_TEST", matches = "true")
@SpringBootTest(classes = DeployedStorageConnectionTests.ConnectionConfiguration.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {"spring.flyway.enabled=false", "spring.sql.init.mode=never"})
class DeployedStorageConnectionTests {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private RedisConnectionFactory redisConnections;

    @Test
    void connectsToMysqlUsingApplicationConfiguration() throws Exception {
        try (var connection = dataSource.getConnection();
                var statement = connection.createStatement()) {
            try (var result = statement.executeQuery("SELECT 1, VERSION(), DATABASE()")) {
                assertThat(result.next()).isTrue();
                assertThat(result.getInt(1)).isEqualTo(1);
                assertThat(result.getString(2)).isEqualTo("8.4.13");
                assertThat(result.getString(3)).isEqualTo("svc_identity");
            }
            try (var result = statement.executeQuery("SELECT email FROM account LIMIT 0")) {
                assertThat(result.next()).isFalse();
            }
        }
    }

    @Test
    void deployedEmailColumnMatchesSignupComparisonContract() throws Exception {
        try (var connection = dataSource.getConnection();
                var statement = connection.createStatement();
                var result = statement.executeQuery("""
                        SELECT COLUMN_TYPE, COLLATION_NAME, IS_NULLABLE
                        FROM information_schema.COLUMNS
                        WHERE TABLE_SCHEMA = 'svc_identity'
                          AND TABLE_NAME = 'account' AND COLUMN_NAME = 'email'
                        """)) {
            assertThat(result.next()).isTrue();
            assertThat(result.getString("COLUMN_TYPE")).isEqualTo("varchar(254)");
            assertThat(result.getString("COLLATION_NAME")).isEqualTo("utf8mb4_0900_ai_ci");
            assertThat(result.getString("IS_NULLABLE")).isEqualTo("NO");
            assertThat(result.next()).isFalse();
        }
    }

    @Test
    void deployedEmailUniqueConstraintCoversOnlyTheCompleteEmailColumn() throws Exception {
        try (var connection = dataSource.getConnection();
                var statement = connection.createStatement();
                var result = statement.executeQuery("""
                        SELECT COLUMN_NAME, NON_UNIQUE, SEQ_IN_INDEX, SUB_PART
                        FROM information_schema.STATISTICS
                        WHERE TABLE_SCHEMA = 'svc_identity'
                          AND TABLE_NAME = 'account' AND INDEX_NAME = 'uk_account_email'
                        """)) {
            assertThat(result.next()).isTrue();
            assertThat(result.getString("COLUMN_NAME")).isEqualTo("email");
            assertThat(result.getInt("NON_UNIQUE")).isZero();
            assertThat(result.getInt("SEQ_IN_INDEX")).isEqualTo(1);
            assertThat(result.getObject("SUB_PART")).isNull();
            assertThat(result.next()).isFalse();
        }
    }

    @Test
    void connectsToRedisUsingApplicationConfiguration() {
        try (var connection = redisConnections.getConnection()) {
            assertThat(connection.ping()).isEqualTo("PONG");
            assertThat(connection.serverCommands().info("server").getProperty("redis_version"))
                    .isEqualTo("8.2.11");
        }
    }

    // Load Boot's real connection beans without starting email delivery or application workflows.
    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class ConnectionConfiguration {
    }
}
