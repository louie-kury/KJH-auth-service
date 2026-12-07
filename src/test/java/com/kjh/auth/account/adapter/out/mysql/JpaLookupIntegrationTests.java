package com.kjh.auth.account.adapter.out.mysql;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.LoginId;
import com.kjh.auth.account.domain.Nickname;
import com.kjh.auth.login.application.port.out.LoginCredentialCommit.CommitRequest;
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
    private static ProfileSetupStoreAdapter profileSetups;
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
        factory.setPackagesToScan("com.kjh.auth.account.adapter.out.mysql");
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
        profileSetups = new ProfileSetupStoreAdapter(accounts, loginCredentials, profiles,
                new JpaTransactionManager(factory.getObject()));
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
        assertThat(sql.substring(0, sql.indexOf(" from ")).split(",")).hasSize(5);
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

    @Test
    void boundsPendingQueriesToTheSweepCapturedBeforeANewAccountArrives() {
        jdbc.update("UPDATE account SET profile_setup_status = 'PENDING' WHERE id = ?", accountId);
        long upperId = profileSetups.pendingUpperId();
        String laterUuid = UUID.randomUUID().toString();
        try {
            jdbc.update("""
                    INSERT INTO account (uuid, status, profile_setup_status, name, phone_number, gender, birth_date,
                                         address, email, terms_agreed, created_at, updated_at)
                    VALUES (?, 'ACTIVE', 'PENDING', 'Test User', '01000000000', 'UNKNOWN', '2000-01-01',
                            'Test Address', ?, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                    """, laterUuid, laterUuid + "@example.test");
            long laterId = jdbc.queryForObject("SELECT id FROM account WHERE uuid = ?", Long.class, laterUuid);
            assertThat(laterId).isGreaterThan(upperId);
            assertThat(profileSetups.pendingUpperId()).isEqualTo(laterId);
            assertThat(profileSetups.pendingAfter(0, upperId, 100))
                    .extracting(com.kjh.auth.signup.application.port.out.ProfileSetupStore.PendingAccount::id)
                    .contains(accountId).doesNotContain(laterId);
            assertThat(profileSetups.pendingAfter(accountId, laterId, 100))
                    .extracting(com.kjh.auth.signup.application.port.out.ProfileSetupStore.PendingAccount::id)
                    .contains(laterId).doesNotContain(accountId);
        } finally {
            jdbc.update("DELETE FROM account WHERE uuid = ?", laterUuid);
        }
    }

    @Test
    void allowsPendingCaregiverProfilesAndRejectsNicknameConflictsAtLogin() {
        for (String status : List.of("PENDING", "NICKNAME_CONFLICT", "COMPLETED")) {
            jdbc.update("UPDATE account SET profile_setup_status = ? WHERE id = ?", status, accountId);
            boolean expected = !status.equals("NICKNAME_CONFLICT");
            assertThat(credentials.findByLoginId(new LoginId(loginId)).orElseThrow().eligible()).isEqualTo(expected);
            assertThat(credentialCommit.commit(new CommitRequest(accountId, uuid, "Original-Hash", null)))
                    .isEqualTo(expected);
        }
    }

    @Test
    void serializesConcurrentProfileAttemptsAndPersistsConflictBeforeResume() throws Exception {
        jdbc.update("UPDATE account SET profile_setup_status = 'PENDING' WHERE id = ?", accountId);
        String storedUuid = uuid.toString().toUpperCase(Locale.ROOT);
        var entered = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        java.util.function.UnaryOperator<com.kjh.auth.signup.application.port.out.ProfileSetupStore.Setup> operation =
                setup -> {
                    if (setup.status() != com.kjh.auth.account.domain.ProfileSetupStatus.PENDING) {
                        return setup;
                    }
                    calls.incrementAndGet();
                    entered.countDown();
                    try {
                        if (!release.await(10, java.util.concurrent.TimeUnit.SECONDS)) {
                            throw new IllegalStateException("test timeout");
                        }
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(exception);
                    }
                    return setup.withProfile(setup.nickname(),
                            com.kjh.auth.account.domain.ProfileSetupStatus.NICKNAME_CONFLICT);
                };
        try {
            var first = executor.submit(() -> profileSetups.updateLocked(storedUuid, operation));
            assertThat(entered.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            var second = executor.submit(() -> profileSetups.updateLocked(storedUuid, operation));
            release.countDown();
            first.get(10, java.util.concurrent.TimeUnit.SECONDS);
            second.get(10, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(calls.get()).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT profile_setup_status FROM account WHERE id = ?", String.class,
                    accountId)).isEqualTo("NICKNAME_CONFLICT");
            profileSetups.updateLocked(storedUuid, setup -> setup.withProfile("New" + suffix,
                    com.kjh.auth.account.domain.ProfileSetupStatus.COMPLETED));
            assertThat(credentials.findByLoginId(new LoginId(loginId)).orElseThrow().eligible()).isTrue();
            assertThat(jdbc.queryForObject("SELECT nickname FROM user_profile WHERE account_id = ?", String.class,
                    accountId)).isEqualTo("New" + suffix);
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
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
            assertThat(credentialCommit.commit(new CommitRequest(accountId, uuid, "Original-Hash", null)))
                    .isEqualTo(existingSqlResult);
        } finally {
            jdbc.execute("""
                    ALTER TABLE account MODIFY status VARCHAR(20) CHARACTER SET utf8mb4
                    COLLATE utf8mb4_0900_bin NOT NULL
                    """);
        }
    }
}
