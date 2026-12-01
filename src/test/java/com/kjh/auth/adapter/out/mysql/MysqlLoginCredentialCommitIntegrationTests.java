package com.kjh.auth.adapter.out.mysql;

import com.kjh.auth.adapter.out.mysql.repository.AccountRepository;
import com.kjh.auth.adapter.out.mysql.repository.LoginCredentialRepository;

import com.kjh.auth.application.port.out.LoginCredentialCommit;
import com.kjh.auth.application.service.command.LoginCredentialVerifier.VerifiedCredentials;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;

import java.sql.Connection;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

@EnabledIfEnvironmentVariable(named = "AUTH001_TEST_MYSQL_PORT", matches = "[0-9]+")
class MysqlLoginCredentialCommitIntegrationTests {
    private static final String ORIGINAL = "Original-Hash";
    private static final String REPLACEMENT = "replacement-test-hash";
    private static DriverManagerDataSource dataSource;
    private static JdbcTemplate jdbc;
    private static MysqlLoginCredentialCommit credentialCommit;
    private static LocalContainerEntityManagerFactoryBean factory;

    private final UUID uuid = UUID.randomUUID();
    private Long accountId;

    @BeforeAll
    static void applyExistingMigrationToIsolatedDatabase() {
        int port = Integer.parseInt(System.getenv("AUTH001_TEST_MYSQL_PORT"));
        dataSource = new DriverManagerDataSource(
                "jdbc:mysql://127.0.0.1:" + port + "/svc_identity?connectTimeout=3000&socketTimeout=8000",
                "auth001", "auth001_test_password");
        Flyway.configure().dataSource(dataSource).load().migrate();
        jdbc = new JdbcTemplate(dataSource);
        factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(dataSource);
        factory.setPackagesToScan("com.kjh.auth.adapter.out.mysql.entity");
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate"));
        factory.afterPropertiesSet();
        var entityManager = SharedEntityManagerCreator.createSharedEntityManager(factory.getObject());
        var repositories = new JpaRepositoryFactory(entityManager);
        credentialCommit = new MysqlLoginCredentialCommit(repositories.getRepository(AccountRepository.class),
                repositories.getRepository(LoginCredentialRepository.class), new JpaTransactionManager(factory.getObject()));
    }

    @AfterAll
    static void closeJpa() {
        if (factory != null) {
            factory.destroy();
        }
    }

    @BeforeEach
    void createActiveAccount() {
        jdbc.update("""
                INSERT INTO account (uuid, status, name, phone_number, gender, birth_date, address,
                                     email, terms_agreed, created_at, updated_at)
                VALUES (?, 'ACTIVE', 'Test User', '01000000000', 'UNKNOWN', '2000-01-01',
                        'Test Address', ?, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, uuid.toString().toUpperCase(Locale.ROOT), uuid + "@example.test");
        accountId = jdbc.queryForObject("SELECT id FROM account WHERE email = ?", Long.class, uuid + "@example.test");
        jdbc.update("""
                INSERT INTO login_credential (account_id, login_id, password_hash, created_at, updated_at)
                VALUES (?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, accountId, "login" + accountId, ORIGINAL);
    }

    @AfterEach
    void removeAccount() {
        if (accountId != null) {
            jdbc.update("DELETE FROM login_credential WHERE account_id = ?", accountId);
            jdbc.update("DELETE FROM account WHERE id = ?", accountId);
        }
    }

    @Test
    void commitsRehashAndRejectsMismatchedSnapshotOrIneligibleAccount() {
        assertThat(credentialCommit.commit(new VerifiedCredentials(accountId, UUID.randomUUID(), ORIGINAL, REPLACEMENT)))
                .isFalse();
        assertThat(credentialCommit.commit(snapshot(ORIGINAL.toLowerCase(Locale.ROOT), REPLACEMENT))).isFalse();

        jdbc.update("UPDATE account SET status = 'SUSPENDED' WHERE id = ?", accountId);
        assertThat(credentialCommit.commit(snapshot(ORIGINAL, REPLACEMENT))).isFalse();
        jdbc.update("UPDATE account SET status = 'ACTIVE', deleted_at = CURRENT_TIMESTAMP WHERE id = ?", accountId);
        assertThat(credentialCommit.commit(snapshot(ORIGINAL, REPLACEMENT))).isFalse();
        assertThat(passwordHash()).isEqualTo(ORIGINAL);

        jdbc.update("UPDATE account SET deleted_at = NULL WHERE id = ?", accountId);
        jdbc.update("UPDATE login_credential SET updated_at = '2000-01-01 00:00:00' WHERE account_id = ?", accountId);
        assertThat(credentialCommit.commit(snapshot(ORIGINAL, REPLACEMENT))).isTrue();
        assertThat(credentialCommit.commit(snapshot(ORIGINAL, null))).isFalse();
        assertThat(passwordHash()).isEqualTo(REPLACEMENT);
        assertThat(jdbc.queryForObject("""
                SELECT updated_at BETWEEN CURRENT_TIMESTAMP - INTERVAL 1 MINUTE AND CURRENT_TIMESTAMP
                FROM login_credential WHERE account_id = ?
                """, Boolean.class, accountId)).isTrue();
    }

    @Test
    void preservesHashAndUpdateTimestampWhenNoRehashIsNeeded() {
        jdbc.update("UPDATE login_credential SET updated_at = '2000-01-01 00:00:00' WHERE account_id = ?", accountId);

        assertThat(credentialCommit.commit(snapshot(ORIGINAL, null))).isTrue();

        assertThat(passwordHash()).isEqualTo(ORIGINAL);
        assertThat(jdbc.queryForObject("""
                SELECT updated_at = '2000-01-01 00:00:00' FROM login_credential WHERE account_id = ?
                """, Boolean.class, accountId)).isTrue();
    }

    @Test
    void rollsBackAndReleasesTheLockWhenMysqlRejectsTheHashUpdate() {
        String trigger = "reject_rehash_" + uuid.toString().replace("-", "");
        jdbc.execute("""
                CREATE TRIGGER %s BEFORE UPDATE ON login_credential
                FOR EACH ROW BEGIN
                    IF OLD.account_id = %d THEN
                        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Test rehash failure';
                    END IF;
                END
                """.formatted(trigger, accountId));
        try {
            assertThatExceptionOfType(LoginCredentialCommit.UnavailableException.class)
                    .isThrownBy(() -> credentialCommit.commit(snapshot(ORIGINAL, REPLACEMENT)));
            assertThat(passwordHash()).isEqualTo(ORIGINAL);
        } finally {
            jdbc.execute("DROP TRIGGER " + trigger);
        }
        assertThat(credentialCommit.commit(snapshot(ORIGINAL, REPLACEMENT))).isTrue();
        assertThat(passwordHash()).isEqualTo(REPLACEMENT);
    }

    @Test
    void acceptsOnlyOneOfTwoConcurrentRehashesAgainstTheSameOldHash() throws Exception {
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var first = executor.submit(() -> {
                start.await();
                return credentialCommit.commit(snapshot(ORIGINAL, REPLACEMENT));
            });
            var second = executor.submit(() -> {
                start.await();
                return credentialCommit.commit(snapshot(ORIGINAL, "second-replacement"));
            });
            start.countDown();

            boolean firstAccepted = first.get(10, TimeUnit.SECONDS);
            boolean secondAccepted = second.get(10, TimeUnit.SECONDS);
            assertThat(firstAccepted).isNotEqualTo(secondAccepted);
            assertThat(passwordHash()).isEqualTo(firstAccepted ? REPLACEMENT : "second-replacement");
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void waitsForAConflictingWriteAndRejectsTheNewlyCommittedHash() throws Exception {
        var executor = Executors.newSingleThreadExecutor();
        try (Connection writer = dataSource.getConnection()) {
            writer.setAutoCommit(false);
            try (var update = writer.prepareStatement(
                    "UPDATE login_credential SET password_hash = ? WHERE account_id = ?")) {
                update.setString(1, "concurrent-password-change");
                update.setLong(2, accountId);
                assertThat(update.executeUpdate()).isEqualTo(1);
            }
            var started = new CountDownLatch(1);
            var commit = executor.submit(() -> {
                started.countDown();
                return credentialCommit.commit(snapshot(ORIGINAL, REPLACEMENT));
            });
            assertThat(started.await(3, TimeUnit.SECONDS)).isTrue();
            assertThatExceptionOfType(TimeoutException.class).isThrownBy(() -> commit.get(250, TimeUnit.MILLISECONDS));
            writer.commit();

            assertThat(commit.get(10, TimeUnit.SECONDS)).isFalse();
            assertThat(passwordHash()).isEqualTo("concurrent-password-change");
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void waitsForAnAccountStatusChangeAndRejectsTheNewlySuspendedAccount() throws Exception {
        var executor = Executors.newSingleThreadExecutor();
        try (Connection writer = dataSource.getConnection()) {
            writer.setAutoCommit(false);
            try (var update = writer.prepareStatement("UPDATE account SET status = 'SUSPENDED' WHERE id = ?")) {
                update.setLong(1, accountId);
                assertThat(update.executeUpdate()).isEqualTo(1);
            }
            var started = new CountDownLatch(1);
            var commit = executor.submit(() -> {
                started.countDown();
                return credentialCommit.commit(snapshot(ORIGINAL, REPLACEMENT));
            });
            assertThat(started.await(3, TimeUnit.SECONDS)).isTrue();
            assertThatExceptionOfType(TimeoutException.class).isThrownBy(() -> commit.get(250, TimeUnit.MILLISECONDS));
            writer.commit();

            assertThat(commit.get(10, TimeUnit.SECONDS)).isFalse();
            assertThat(passwordHash()).isEqualTo(ORIGINAL);
        } finally {
            executor.shutdownNow();
        }
    }

    private VerifiedCredentials snapshot(String verifiedHash, String replacement) {
        return new VerifiedCredentials(accountId, uuid, verifiedHash, replacement);
    }

    private String passwordHash() {
        return jdbc.queryForObject("SELECT password_hash FROM login_credential WHERE account_id = ?", String.class,
                accountId);
    }
}
