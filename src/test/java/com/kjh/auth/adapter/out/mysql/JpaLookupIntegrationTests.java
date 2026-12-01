package com.kjh.auth.adapter.out.mysql;

import com.kjh.auth.adapter.out.mysql.repository.AccountRepository;
import com.kjh.auth.adapter.out.mysql.repository.LoginCredentialRepository;
import com.kjh.auth.adapter.out.mysql.repository.UserProfileRepository;

import com.kjh.auth.domain.model.Email;
import com.kjh.auth.domain.model.LoginId;
import com.kjh.auth.domain.model.Nickname;
import com.kjh.auth.application.service.command.LoginCredentialVerifier.VerifiedCredentials;
import org.flywaydb.core.Flyway;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;

import java.util.Locale;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "AUTH001_TEST_MYSQL_PORT", matches = "[0-9]+")
class JpaLookupIntegrationTests {
    private static LocalContainerEntityManagerFactoryBean factory;
    private static JdbcTemplate jdbc;
    private static EmailLookupAdapter emails;
    private static LoginIdLookupAdapter loginIds;
    private static NicknameLookupAdapter nicknames;
    private static MysqlLoginCredentialLookup credentials;
    private static MysqlLoginCredentialCommit credentialCommit;
    private static final List<String> statements = new ArrayList<>();

    private final UUID uuid = UUID.randomUUID();
    private final String suffix = uuid.toString().replace("-", "").substring(0, 8);
    private final String loginId = "User" + suffix;
    private final String nickname = "N" + suffix;
    private final String email = "User" + suffix + "@example.test";
    private Long accountId;

    @BeforeAll
    static void configureJpaAgainstIsolatedDatabase() {
        int port = Integer.parseInt(System.getenv("AUTH001_TEST_MYSQL_PORT"));
        var dataSource = new DriverManagerDataSource(
                "jdbc:mysql://127.0.0.1:" + port + "/svc_identity?connectTimeout=3000&socketTimeout=8000",
                "auth001", "auth001_test_password");
        Flyway.configure().dataSource(dataSource).load().migrate();
        jdbc = new JdbcTemplate(dataSource);
        factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(dataSource);
        factory.setPackagesToScan("com.kjh.auth.adapter.out.mysql.entity");
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate",
                "hibernate.session_factory.statement_inspector", (StatementInspector) sql -> {
                    statements.add(sql);
                    return sql;
                }));
        factory.afterPropertiesSet();
        var entityManager = SharedEntityManagerCreator.createSharedEntityManager(factory.getObject());
        var repositories = new JpaRepositoryFactory(entityManager);
        var accounts = repositories.getRepository(AccountRepository.class);
        var loginCredentials = repositories.getRepository(LoginCredentialRepository.class);
        var profiles = repositories.getRepository(UserProfileRepository.class);
        emails = new EmailLookupAdapter(accounts);
        loginIds = new LoginIdLookupAdapter(loginCredentials);
        nicknames = new NicknameLookupAdapter(profiles);
        credentials = new MysqlLoginCredentialLookup(loginCredentials);
        credentialCommit = new MysqlLoginCredentialCommit(accounts, loginCredentials,
                new JpaTransactionManager(factory.getObject()));
    }

    @AfterAll
    static void closeJpa() {
        if (factory != null) {
            factory.destroy();
        }
    }

    @BeforeEach
    void insertExistingSchemaFixture() {
        jdbc.update("""
                INSERT INTO account (uuid, status, name, phone_number, gender, birth_date, address,
                                     email, terms_agreed, created_at, updated_at)
                VALUES (?, 'ACTIVE', 'Test User', '01000000000', 'UNKNOWN', '2000-01-01',
                        'Test Address', ?, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, uuid.toString().toUpperCase(Locale.ROOT), email);
        accountId = jdbc.queryForObject("SELECT id FROM account WHERE email = ?", Long.class, email);
        jdbc.update("""
                INSERT INTO login_credential (account_id, login_id, password_hash, created_at, updated_at)
                VALUES (?, ?, 'Original-Hash', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, accountId, loginId);
        jdbc.update("""
                INSERT INTO user_profile (account_id, nickname, user_type, created_at, updated_at)
                VALUES (?, ?, 'CAREGIVER', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, accountId, nickname);
    }

    @AfterEach
    void removeOnlyThisFixture() {
        if (accountId != null) {
            jdbc.update("DELETE FROM user_profile WHERE account_id = ?", accountId);
            jdbc.update("DELETE FROM login_credential WHERE account_id = ?", accountId);
            jdbc.update("DELETE FROM account WHERE id = ?", accountId);
        }
    }

    @Test
    void preservesMysqlCaseInsensitiveComparisonAndReturnsDetachedLoginSnapshot() {
        assertThat(emails.exists(new Email(email.toUpperCase(Locale.ROOT)))).isTrue();
        assertThat(loginIds.exists(new LoginId(loginId.toLowerCase(Locale.ROOT)))).isTrue();
        assertThat(nicknames.exists(new Nickname(nickname.toLowerCase(Locale.ROOT)))).isTrue();

        statements.clear();
        var credential = credentials.findByLoginId(new LoginId(loginId.toLowerCase(Locale.ROOT))).orElseThrow();
        assertThat(statements).hasSize(1);
        String sql = statements.get(0).toLowerCase(Locale.ROOT);
        assertThat(sql.substring(0, sql.indexOf(" from ")).split(",")).hasSize(4);
        assertThat(credential.accountId()).isEqualTo(accountId);
        assertThat(credential.accountUuid()).isEqualTo(uuid);
        assertThat(credential.passwordHash()).isEqualTo("Original-Hash");
        assertThat(credential.eligible()).isTrue();
        assertThat(credentials.findByLoginId(new LoginId("Missing" + suffix))).isEmpty();
    }

    @Test
    void preservesIneligibleAccountAndNullablePasswordHashResults() {
        jdbc.update("UPDATE account SET status = 'SUSPENDED' WHERE id = ?", accountId);
        assertThat(credentials.findByLoginId(new LoginId(loginId)).orElseThrow().eligible()).isFalse();

        jdbc.update("UPDATE account SET status = 'ACTIVE', deleted_at = CURRENT_TIMESTAMP WHERE id = ?", accountId);
        assertThat(credentials.findByLoginId(new LoginId(loginId)).orElseThrow().eligible()).isFalse();

        jdbc.update("UPDATE account SET deleted_at = NULL WHERE id = ?", accountId);
        jdbc.update("UPDATE login_credential SET password_hash = NULL WHERE account_id = ?", accountId);
        var credential = credentials.findByLoginId(new LoginId(loginId)).orElseThrow();
        assertThat(credential.eligible()).isTrue();
        assertThat(credential.passwordHash()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"utf8mb4_0900_bin, false", "utf8mb4_0900_ai_ci, true"})
    void matchesExistingSqlStatusComparisonForTheColumnCollation(String collation, boolean expected) {
        try {
            jdbc.execute("ALTER TABLE account MODIFY status VARCHAR(20) CHARACTER SET utf8mb4 COLLATE "
                    + collation + " NOT NULL");
            jdbc.update("UPDATE account SET status = 'Active' WHERE id = ?", accountId);
            Boolean existingSqlResult = jdbc.queryForObject("""
                    SELECT status = 'ACTIVE' AND deleted_at IS NULL FROM account WHERE id = ?
                    """, Boolean.class, accountId);

            assertThat(existingSqlResult).isEqualTo(expected);
            assertThat(credentials.findByLoginId(new LoginId(loginId)).orElseThrow().eligible())
                    .isEqualTo(existingSqlResult);
            assertThat(credentialCommit.commit(new VerifiedCredentials(accountId, uuid, "Original-Hash", null)))
                    .isEqualTo(existingSqlResult);
        } finally {
            jdbc.execute("""
                    ALTER TABLE account MODIFY status VARCHAR(20) CHARACTER SET utf8mb4
                    COLLATE utf8mb4_0900_bin NOT NULL
                    """);
        }
    }
}
