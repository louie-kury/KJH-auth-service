package com.kjh.auth.account.adapter.out.mysql;

import static org.junit.jupiter.api.Assertions.*;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.ProfileSetupStatus;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;

@EnabledIfEnvironmentVariable(named = "AUTH_RECOVERY_TEST_MYSQL_URL", matches = ".+")
class MysqlRecoveryAccountLookupIntegrationTest {
    private static LocalContainerEntityManagerFactoryBean factory;
    private EntityManager entityManager;
    private MysqlRecoveryAccountLookup lookup;
    private final String uuid = UUID.randomUUID().toString();
    private final Email email = new Email(uuid + "@example.com");
    private final String loginId = "recovery-" + uuid;

    @BeforeAll
    static void connect() {
        String url = System.getenv("AUTH_RECOVERY_TEST_MYSQL_URL");
        if (!url.matches("jdbc:mysql://(?:127[.]0[.]0[.]1|localhost):[0-9]+/auth_recovery_test(?:[?].*)?")) {
            throw new IllegalArgumentException("Use a local, dedicated auth_recovery_test database");
        }
        var dataSource = new DriverManagerDataSource(url,
                System.getenv("AUTH_RECOVERY_TEST_MYSQL_USER"), System.getenv("AUTH_RECOVERY_TEST_MYSQL_PASSWORD"));
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
        factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(dataSource);
        factory.setPackagesToScan("com.kjh.auth.account.adapter.out.mysql");
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate"));
        factory.afterPropertiesSet();
    }

    @AfterAll
    static void disconnect() {
        if (factory != null) {
            factory.destroy();
        }
    }

    @BeforeEach
    void begin() {
        entityManager = factory.getObject().createEntityManager();
        entityManager.getTransaction().begin();
        var credentials = new JpaRepositoryFactory(entityManager).getRepository(LoginCredentialRepository.class);
        lookup = new MysqlRecoveryAccountLookup(credentials);
    }

    @AfterEach
    void rollback() {
        if (entityManager != null) {
            if (entityManager.getTransaction().isActive()) {
                entityManager.getTransaction().rollback();
            }
            entityManager.close();
        }
    }

    @ParameterizedTest
    @CsvSource({"ACTIVE,COMPLETED,true", "ACTIVE,PENDING,true", "ACTIVE,NICKNAME_CONFLICT,true",
            "SUSPENDED,COMPLETED,false", "PENDING,COMPLETED,false", "WITHDRAWN,COMPLETED,false"})
    void realQueryFiltersAccountStatusIndependentlyOfProfile(String status, String profile, boolean recoverable) {
        AccountEntity account = account(status, profile);
        entityManager.persist(new LoginCredentialEntity(account, loginId, "test-only-password-hash"));
        flush();
        assertEquals(recoverable ? Optional.of(loginId) : Optional.empty(), lookup.findLoginId(email));
        assertEquals(recoverable ? Optional.of(uuid) : Optional.empty(), resetAccount(loginId, email));
        assertEquals(recoverable ? Optional.of(uuid) : Optional.empty(),
                resetAccount(loginId.toUpperCase(java.util.Locale.ROOT), email));
        assertEquals(Optional.empty(), resetAccount("other-login", email));
        assertEquals(Optional.empty(), resetAccount(loginId, new Email("other@example.com")));
    }

    @Test
    void deletedActiveAccountIsNotRecoverable() {
        AccountEntity account = account("ACTIVE", "COMPLETED");
        entityManager.persist(new LoginCredentialEntity(account, loginId, "test-only-password-hash"));
        entityManager.flush();
        entityManager.createNativeQuery("update account set deleted_at = current_timestamp where id = :id")
                .setParameter("id", account.id()).executeUpdate();
        entityManager.clear();
        assertEquals(Optional.empty(), lookup.findLoginId(email));
        assertEquals(Optional.empty(), resetAccount(loginId, email));
    }

    @ParameterizedTest
    @NullAndEmptySource
    void missingPasswordIsNotRecoverable(String passwordHash) {
        AccountEntity account = account("ACTIVE", "COMPLETED");
        entityManager.persist(new LoginCredentialEntity(account, loginId, passwordHash));
        flush();
        assertEquals(Optional.empty(), lookup.findLoginId(email));
        assertEquals(Optional.empty(), resetAccount(loginId, email));
    }

    @Test
    void emptyLoginIdIsNotRecoverable() {
        AccountEntity account = account("ACTIVE", "COMPLETED");
        entityManager.persist(new LoginCredentialEntity(account, "", "test-only-password-hash"));
        flush();
        assertEquals(Optional.empty(), lookup.findLoginId(email));
        assertEquals(Optional.empty(), resetAccount(loginId, email));
    }

    @Test
    void accountWithoutLocalCredentialIsNotRecoverable() {
        account("ACTIVE", "COMPLETED");
        flush();
        assertEquals(Optional.empty(), lookup.findLoginId(email));
        assertEquals(Optional.empty(), resetAccount(loginId, email));
    }

    @Test
    void normalizedEmailFindsOnlyItsOwner() {
        AccountEntity account = account("ACTIVE", "COMPLETED");
        entityManager.persist(new LoginCredentialEntity(account, loginId, "test-only-password-hash"));
        flush();
        assertEquals(Optional.of(loginId), lookup.findLoginId(new Email(" " + email.value().toUpperCase(java.util.Locale.ROOT) + " ")));
        assertEquals(Optional.empty(), lookup.findLoginId(new Email("other-" + uuid + "@example.com")));
    }

    private AccountEntity account(String status, String profile) {
        var account = new AccountEntity(uuid, email.value(), status, "테스트", "01000000000", "UNKNOWN",
                LocalDate.of(2000, 1, 1), "테스트 주소", true);
        account.updateProfileSetupStatus(ProfileSetupStatus.valueOf(profile));
        entityManager.persist(account);
        return account;
    }

    private void flush() {
        entityManager.flush();
        entityManager.clear();
    }
    private Optional<String> resetAccount(String id, Email address) {
        return new JpaRepositoryFactory(entityManager).getRepository(LoginCredentialRepository.class)
                .findPasswordResetAccount(id, address.value());
    }

}
