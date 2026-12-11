package com.kjh.auth.account.adapter.out.mysql;

import static org.junit.jupiter.api.Assertions.*;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.Nickname;
import com.kjh.auth.login.application.port.out.SocialAccountStore;
import com.kjh.auth.login.application.port.out.SocialAccountStore.LinkedAccount;
import com.kjh.auth.login.application.port.out.SocialIdentityPort.SocialIdentity;
import com.kjh.auth.login.domain.SocialProvider;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.support.TransactionTemplate;

@EnabledIfEnvironmentVariable(named = "AUTH_RECOVERY_TEST_MYSQL_URL", matches = ".+")
class SocialLoginFlowIntegrationTest {
    private static LocalContainerEntityManagerFactoryBean factory;
    private static JpaTransactionManager transactions;
    private static EntityManager entityManager;
    private static AccountRepository accounts;
    private static LoginCredentialRepository credentials;
    private static UserProfileRepository profiles;
    private static SocialAuthRepository socialAuths;
    private final List<String> uuids = new ArrayList<>();
    private final String providerId = UUID.randomUUID().toString();
    private final Email email = new Email("s" + providerId.substring(0, 8) + "@example.com");
    private final SocialIdentity identity = new SocialIdentity(SocialProvider.KAKAO, providerId, email.value());
    private MysqlSocialAccountStore store;

    @BeforeAll
    static void connect() {
        String url = System.getenv("AUTH_RECOVERY_TEST_MYSQL_URL");
        if (!url.matches("jdbc:mysql://(?:127[.]0[.]0[.]1|localhost):[0-9]+/auth_recovery_test(?:[?].*)?")) {
            throw new IllegalArgumentException("Use dedicated local auth_recovery_test");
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
        transactions = new JpaTransactionManager(factory.getObject());
        entityManager = SharedEntityManagerCreator.createSharedEntityManager(factory.getObject());
        var repositories = new JpaRepositoryFactory(entityManager);
        accounts = repositories.getRepository(AccountRepository.class);
        credentials = repositories.getRepository(LoginCredentialRepository.class);
        profiles = repositories.getRepository(UserProfileRepository.class);
        socialAuths = repositories.getRepository(SocialAuthRepository.class);
    }

    @AfterAll
    static void disconnect() {
        if (factory != null) {
            factory.destroy();
        }
    }

    @AfterEach
    void clean() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            for (String uuid : uuids) {
                for (String table : List.of("social_auth", "user_profile", "login_credential")) {
                    entityManager.createNativeQuery("delete from " + table
                            + " where account_id = (select id from account where uuid = :uuid)")
                            .setParameter("uuid", uuid).executeUpdate();
                }
                entityManager.createNativeQuery("delete from account where uuid = :uuid")
                        .setParameter("uuid", uuid).executeUpdate();
            }
        });
    }

    @Test
    void firstLoginCreatesCredentiallessAccountAndLaterLoginsReuseIt() {
        LinkedAccount created = resolve(identity);
        assertTrue(created.created());
        assertEquals(0L, entityManager.createNativeQuery("select count(*) from login_credential where account_id = :id")
                .setParameter("id", created.id()).getSingleResult());
        assertEquals("PENDING", accounts.findById(created.id()).orElseThrow().profileSetupStatus().name());

        LinkedAccount again = resolve(identity);
        assertFalse(again.created());
        assertEquals(created.uuid(), again.uuid());
        assertEquals(Boolean.TRUE, store().createSessionIfLinked(again, identity, () -> true).orElseThrow());
    }

    @Test
    void existingEmailIsNotLinked() {
        LinkedAccount other = resolve(new SocialIdentity(SocialProvider.GOOGLE, providerId, email.value()));
        assertThrows(SocialAccountStore.EmailAlreadyRegisteredException.class, () -> resolve(identity));
        assertTrue(socialAuths.findLink("kakao", providerId).isEmpty());
        assertTrue(socialAuths.linked(other.id(), "google", providerId));
    }

    @Test
    void missingEmailStillLogsInExistingLinkButBlocksNewSignup() {
        LinkedAccount linked = resolve(identity);
        // Email consent withdrawn after signup: the provider no longer shares it.
        LinkedAccount again = store().resolve(identity, null, "홍길동", Nickname.random());
        assertEquals(linked.uuid(), again.uuid());
        assertFalse(again.created());

        var unlinked = new SocialIdentity(SocialProvider.KAKAO, providerId + "x", null);
        assertThrows(SocialAccountStore.EmailRequiredException.class,
                () -> store().resolve(unlinked, null, "홍길동", Nickname.random()));
        assertTrue(socialAuths.findLink("kakao", providerId + "x").isEmpty());
    }

    @Test
    void concurrentFirstLoginsResolveToOneAccount() {
        var first = CompletableFuture.supplyAsync(() -> resolve(identity));
        var second = CompletableFuture.supplyAsync(() -> resolve(identity));
        assertEquals(first.join().uuid(), second.join().uuid());
        assertEquals(1L, entityManager.createNativeQuery(
                "select count(*) from social_auth where provider = 'kakao' and provider_id = :id")
                .setParameter("id", providerId).getSingleResult());
    }

    @Test
    void withdrawalUnlinksSoSessionIsRefusedAndProviderCanSignUpAgain() {
        LinkedAccount linked = resolve(identity);
        new MysqlWithdrawalStoreAdapter(accounts, credentials, profiles, socialAuths, transactions, Clock.systemUTC())
                .withdraw(linked.uuid(), stored -> {
                    assertNull(stored.passwordHash());
                    assertTrue(stored.socialOnly());
                });
        assertTrue(store().createSessionIfLinked(linked, identity, () -> true).isEmpty());

        LinkedAccount rejoined = resolve(identity);
        assertTrue(rejoined.created());
        assertNotEquals(linked.uuid(), rejoined.uuid());
    }

    @Test
    void socialLinkWithNullHashCredentialRowIsNotSocialOnlyAndKeepsAccount() {
        LinkedAccount linked = resolve(identity);
        new TransactionTemplate(transactions).executeWithoutResult(status -> entityManager.createNativeQuery("""
                insert into login_credential (account_id, login_id, password_hash, created_at, updated_at)
                values (:id, :loginId, null, now(), now())
                """).setParameter("id", linked.id()).setParameter("loginId", "n" + providerId)
                .executeUpdate());

        var rejected = new IllegalStateException("authorization rejected");
        var thrown = assertThrows(IllegalStateException.class, () ->
                new MysqlWithdrawalStoreAdapter(accounts, credentials, profiles, socialAuths, transactions,
                        Clock.systemUTC()).withdraw(linked.uuid(), stored -> {
                            assertNull(stored.passwordHash());
                            assertFalse(stored.socialOnly());
                            throw rejected;
                        }));
        assertSame(rejected, thrown);
        assertEquals("ACTIVE", entityManager.createNativeQuery("select status from account where id = :id")
                .setParameter("id", linked.id()).getSingleResult());
        assertTrue(socialAuths.linked(linked.id(), "kakao", providerId));
    }

    private LinkedAccount resolve(SocialIdentity social) {
        LinkedAccount linked = store().resolve(social, email, "홍길동", Nickname.random());
        synchronized (uuids) {
            if (!uuids.contains(linked.uuid().toString())) {
                uuids.add(linked.uuid().toString());
            }
        }
        return linked;
    }

    private MysqlSocialAccountStore store() {
        if (store == null) {
            store = new MysqlSocialAccountStore(accounts, socialAuths, profiles, transactions);
        }
        return store;
    }
}
