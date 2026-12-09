package com.kjh.auth.account.adapter.out.mysql;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.LoginId;
import com.kjh.auth.account.domain.ProfileSetupStatus;
import com.kjh.auth.common.adapter.out.crypto.Argon2PasswordHashAdapter;
import com.kjh.auth.login.adapter.out.redis.RedisSessionStoreAdapter;
import com.kjh.auth.login.application.service.LoginCredentialVerifier;
import com.kjh.auth.login.application.service.LoginFinalization;
import com.kjh.auth.login.application.service.RefreshTokenGenerator;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.domain.SessionStatus;
import com.kjh.auth.recovery.adapter.out.redis.RedisPasswordResetCodeStore;
import com.kjh.auth.recovery.application.exception.PasswordResetException;
import com.kjh.auth.recovery.application.exception.PasswordResetException.Error;
import com.kjh.auth.recovery.application.port.out.PasswordResetCodeStore.Grant;
import com.kjh.auth.recovery.application.port.out.RecoveryRequestLimiter;
import com.kjh.auth.recovery.application.service.PasswordResetSecrets;
import com.kjh.auth.recovery.application.service.PasswordResetService;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.RedisClient;
import jakarta.persistence.EntityManager;
import java.net.URI;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.support.TransactionTemplate;

@EnabledIfEnvironmentVariable(named = "AUTH_RECOVERY_TEST_MYSQL_URL", matches = ".+")
@EnabledIfEnvironmentVariable(named = "AUTH_RECOVERY_TEST_REDIS_URI", matches = ".+")
class PasswordResetFlowIntegrationTest {
    private static LocalContainerEntityManagerFactoryBean factory;
    private static LettuceConnectionFactory connection;
    private static StringRedisTemplate redis;
    private static RedisClient sessionClient;
    private static EntityManager entityManager;
    private static JpaTransactionManager transactions;
    private static AccountRepository accounts;
    private static LoginCredentialRepository credentials;
    private final Argon2PasswordHashAdapter passwords = new Argon2PasswordHashAdapter();
    private final UUID accountId = UUID.randomUUID();
    private final LoginId loginId = new LoginId("r" + accountId.toString().replace("-", "").substring(0, 19));
    private final Email email = new Email(accountId + "@example.com");
    private final RefreshTokenGenerator tokens = new RefreshTokenGenerator(Clock.systemUTC());
    private final Set<String> redisKeys = new HashSet<>();
    private final AtomicReference<String> mailedCode = new AtomicReference<>();
    private RedisSessionStoreAdapter sessions;
    private PasswordResetService service;
    private LoginCredentialVerifier verifier;
    private long databaseId;
    private static final String OLD_PASSWORD = "previous-password-123";
    private static final String NEW_PASSWORD = "replacement-password-456";

    @BeforeAll
    static void connect() {
        String url = System.getenv("AUTH_RECOVERY_TEST_MYSQL_URL");
        URI uri = URI.create(System.getenv("AUTH_RECOVERY_TEST_REDIS_URI"));
        if (!url.matches("jdbc:mysql://(?:127[.]0[.]0[.]1|localhost):[0-9]+/auth_recovery_test(?:[?].*)?")
                || !"redis".equals(uri.getScheme()) || !Set.of("127.0.0.1", "localhost").contains(uri.getHost())
                || uri.getPort() < 1 || !"/15".equals(uri.getPath()) || uri.getUserInfo() != null) {
            throw new IllegalArgumentException("Use dedicated local auth_recovery_test and Redis database 15");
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
        var configuration = new RedisStandaloneConfiguration(uri.getHost(), uri.getPort());
        configuration.setDatabase(15);
        connection = new LettuceConnectionFactory(configuration);
        connection.afterPropertiesSet();
        connection.start();
        redis = new StringRedisTemplate(connection);
        redis.afterPropertiesSet();
        sessionClient = RedisClient.create(uri.toString());
        sessionClient.setOptions(ClientOptions.builder().autoReconnect(false).build());
    }

    @AfterAll
    static void disconnect() {
        if (sessionClient != null) {
            sessionClient.shutdown();
        }
        if (connection != null) {
            connection.destroy();
        }
        if (factory != null) {
            factory.destroy();
        }
    }

    @BeforeEach
    void seed() {
        String hash = passwords.hash(OLD_PASSWORD);
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            var account = new AccountEntity(accountId.toString(), email.value(), "ACTIVE", "테스트", "01000000000",
                    "UNKNOWN", LocalDate.of(2000, 1, 1), "테스트 주소", true);
            account.updateProfileSetupStatus(ProfileSetupStatus.COMPLETED);
            entityManager.persist(account);
            entityManager.persist(new LoginCredentialEntity(account, loginId.value(), hash));
            entityManager.flush();
            databaseId = account.id();
        });
        sessions = new RedisSessionStoreAdapter(sessionClient);
        service = service(sessions);
        verifier = new LoginCredentialVerifier(new MysqlLoginCredentialLookup(credentials), passwords, passwords,
                (id, uuid) -> false);
    }

    @AfterEach
    void clean() throws Exception {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            entityManager.createNativeQuery("delete from login_credential where account_id = :id")
                    .setParameter("id", databaseId).executeUpdate();
            entityManager.createNativeQuery("delete from account where id = :id")
                    .setParameter("id", databaseId).executeUpdate();
        });
        String hash = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(email.value().getBytes(java.nio.charset.StandardCharsets.US_ASCII)));
        redisKeys.addAll(List.of("auth:{password-reset}:pending:" + hash, "auth:{password-reset}:code:" + hash,
                "auth:{password-reset}:code:" + hash + ":attempts", "auth:{password-reset}:code:" + hash + ":grant"));
        redisKeys.add("auth:session:account:" + accountId);
        redis.delete(redisKeys);
    }

    @Test
    void fullFlowChangesLoginAndEndsAllExistingSessionsWithoutAffectingOtherAccounts() {
        UUID previous = createSession(accountId);
        UUID current = createSession(accountId);
        UUID otherAccount = UUID.randomUUID();
        UUID otherSession = createSession(otherAccount);
        String token = verifiedToken();
        service.resetPassword(token, NEW_PASSWORD, NEW_PASSWORD);
        assertTrue(verifier.verify(loginId, OLD_PASSWORD).isEmpty());
        assertTrue(verifier.verify(loginId, NEW_PASSWORD).isPresent());
        assertEquals(SessionStatus.SESSION_REPLACED, sessions.check(accountId, previous));
        assertEquals(SessionStatus.SESSION_LOGGED_OUT, sessions.check(accountId, current));
        assertEquals(SessionStatus.ACTIVE, sessions.check(otherAccount, otherSession));
        assertEquals(Error.INVALID_RESET_TOKEN, assertThrows(PasswordResetException.class,
                () -> service.resetPassword(token, NEW_PASSWORD, NEW_PASSWORD)).error());
    }

    @Test
    void sessionStorageFailureRollsBackPasswordAndRequiresFreshVerification() {
        var failingSessions = mock(SessionStorePort.class);
        doThrow(new SessionStorePort.UnavailableException()).when(failingSessions).revokeAll(accountId);
        service = service(failingSessions);
        String token = verifiedToken();
        assertEquals(Error.SERVICE_UNAVAILABLE, assertThrows(PasswordResetException.class,
                () -> service.resetPassword(token, NEW_PASSWORD, NEW_PASSWORD)).error());
        assertTrue(verifier.verify(loginId, OLD_PASSWORD).isPresent());
        assertTrue(verifier.verify(loginId, NEW_PASSWORD).isEmpty());
        assertEquals(Error.INVALID_RESET_TOKEN, assertThrows(PasswordResetException.class,
                () -> service.resetPassword(token, NEW_PASSWORD, NEW_PASSWORD)).error());
    }

    @Test
    void databaseCommitFailurePreservesPasswordEvenIfSessionsWereAlreadyEnded() {
        UUID current = createSession(accountId);
        var commit = new MysqlPasswordResetCommitAdapter(accounts, credentials, sessions, transactions);
        assertEquals(Error.SERVICE_UNAVAILABLE, assertThrows(PasswordResetException.class,
                () -> commit.reset(new Grant(accountId, loginId, email), "x".repeat(256))).error());
        assertTrue(verifier.verify(loginId, OLD_PASSWORD).isPresent());
        assertEquals(SessionStatus.SESSION_LOGGED_OUT, sessions.check(accountId, current));
    }

    @ParameterizedTest
    @ValueSource(strings = {"email", "SUSPENDED", "WITHDRAWN", "deleted"})
    void changedEmailOrAccountStateInvalidatesPreviouslyVerifiedGrant(String change) {
        String token = verifiedToken();
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            if (change.equals("email")) {
                entityManager.createNativeQuery("update account set email = :email where id = :id")
                        .setParameter("email", "changed-" + email.value())
                        .setParameter("id", databaseId).executeUpdate();
            } else if (change.equals("deleted")) {
                entityManager.createNativeQuery("update account set deleted_at = current_timestamp where id = :id")
                        .setParameter("id", databaseId).executeUpdate();
            } else {
                entityManager.createNativeQuery("update account set status = :status where id = :id")
                        .setParameter("status", change).setParameter("id", databaseId).executeUpdate();
            }
        });
        assertEquals(Error.INVALID_RESET_TOKEN, assertThrows(PasswordResetException.class,
                () -> service.resetPassword(token, NEW_PASSWORD, NEW_PASSWORD)).error());
        String hash = (String) new TransactionTemplate(transactions).execute(status ->
                entityManager.createNativeQuery("select password_hash from login_credential where account_id = :id")
                        .setParameter("id", databaseId).getSingleResult());
        assertTrue(passwords.matches(OLD_PASSWORD, hash));
    }

    @Test
    void eightConcurrentResetsConsumeGrantExactlyOnce() throws Exception {
        String token = verifiedToken();
        var pool = Executors.newFixedThreadPool(8);
        var start = new CountDownLatch(1);
        var tasks = new ArrayList<Callable<Boolean>>();
        for (int index = 0; index < 8; index++) {
            tasks.add(() -> {
                assertTrue(start.await(5, TimeUnit.SECONDS));
                try {
                    service.resetPassword(token, NEW_PASSWORD, NEW_PASSWORD);
                    return true;
                } catch (PasswordResetException exception) {
                    assertEquals(Error.INVALID_RESET_TOKEN, exception.error());
                    return false;
                }
            });
        }
        try {
            var futures = tasks.stream().map(pool::submit).toList();
            start.countDown();
            int successes = 0;
            for (var result : futures) {
                if (result.get(15, TimeUnit.SECONDS)) {
                    successes++;
                }
            }
            assertEquals(1, successes);
            assertTrue(verifier.verify(loginId, NEW_PASSWORD).isPresent());
        } finally {
            start.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void staleLoginCannotReplaceNewPasswordSessionAfterReset() throws Exception {
        var verified = verifier.verify(loginId, OLD_PASSWORD).orElseThrow();
        String token = verifiedToken();
        var reachedCreate = new CountDownLatch(1);
        var continueCreate = new CountDownLatch(1);
        var delayedCredentials = spy(new MysqlLoginCredentialCommit(accounts, credentials, transactions));
        doAnswer(invocation -> {
            Object committed = invocation.callRealMethod();
            reachedCreate.countDown();
            assertTrue(continueCreate.await(10, TimeUnit.SECONDS));
            return committed;
        }).when(delayedCredentials).commit(any());
        var finalization = new LoginFinalization(delayedCredentials, sessions);
        UUID session = UUID.randomUUID();
        var refresh = tokens.generate();
        trackSession(accountId, session, refresh.hash());
        var pool = Executors.newSingleThreadExecutor();
        try {
            var result = pool.submit(() -> finalization.complete(verified, session, refresh));
            assertTrue(reachedCreate.await(10, TimeUnit.SECONDS));
            service.resetPassword(token, NEW_PASSWORD, NEW_PASSWORD);
            var newCredentials = verifier.verify(loginId, NEW_PASSWORD).orElseThrow();
            UUID newSession = UUID.randomUUID();
            var newRefresh = tokens.generate();
            trackSession(accountId, newSession, newRefresh.hash());
            new LoginFinalization(new MysqlLoginCredentialCommit(accounts, credentials, transactions), sessions)
                    .complete(newCredentials, newSession, newRefresh);
            assertEquals(SessionStatus.ACTIVE, sessions.check(accountId, newSession));
            continueCreate.countDown();
            var failure = assertThrows(ExecutionException.class, () -> result.get(10, TimeUnit.SECONDS));
            assertInstanceOf(LoginFinalization.RejectedException.class, failure.getCause());
            assertEquals(SessionStatus.SESSION_INVALID, sessions.check(accountId, session));
            assertEquals(SessionStatus.ACTIVE, sessions.check(accountId, newSession));
        } finally {
            continueCreate.countDown();
            pool.shutdownNow();
        }
    }

    private PasswordResetService service(SessionStorePort sessionStore) {
        return new PasswordResetService(new MysqlPasswordResetAccountLookup(credentials),
                new RedisPasswordResetCodeStore(redis), (address, code) -> mailedCode.set(code),
                mock(RecoveryRequestLimiter.class), new PasswordResetSecrets(
                        Base64.getEncoder().encodeToString(new byte[32])),
                new MysqlPasswordResetCommitAdapter(accounts, credentials, sessionStore, transactions), passwords);
    }

    private String verifiedToken() {
        service.sendCode(loginId, email);
        assertNotNull(mailedCode.get());
        String token = service.verifyCode(loginId, email, mailedCode.get());
        redisKeys.add("auth:{password-reset}:token:" + PasswordResetSecrets.tokenDigest(token));
        return token;
    }

    private UUID createSession(UUID account) {
        UUID session = UUID.randomUUID();
        var token = tokens.generate();
        sessions.create(account, session, token.hash(), token.expiresAt());
        trackSession(account, session, token.hash());
        return session;
    }

    private void trackSession(UUID account, UUID session, String hash) {
        redisKeys.addAll(List.of("auth:session:account:" + account, "auth:session:state:" + session,
                "auth:session:refresh:" + hash));
    }
}
