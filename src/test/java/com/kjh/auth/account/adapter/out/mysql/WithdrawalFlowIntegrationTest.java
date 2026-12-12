package com.kjh.auth.account.adapter.out.mysql;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.kjh.auth.account.domain.Account;
import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.Gender;
import com.kjh.auth.account.domain.LoginId;
import com.kjh.auth.account.domain.Nickname;
import com.kjh.auth.account.domain.ProfileSetupStatus;
import com.kjh.auth.common.adapter.out.crypto.Argon2PasswordHashAdapter;
import com.kjh.auth.login.adapter.out.redis.RedisSessionStoreAdapter;
import com.kjh.auth.login.application.port.out.LoginCredentialCommit.CommitRequest;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.application.service.LoginCredentialVerifier;
import com.kjh.auth.login.application.service.LoginFinalization;
import com.kjh.auth.login.application.service.RefreshTokenGenerator;
import com.kjh.auth.login.domain.SessionStatus;
import com.kjh.auth.withdrawal.application.exception.WithdrawalException;
import com.kjh.auth.withdrawal.application.exception.WithdrawalException.Error;
import com.kjh.auth.login.application.port.out.AccessTokenVerifier.Identity;
import com.kjh.auth.withdrawal.application.service.WithdrawalService;
import com.kjh.auth.withdrawal.application.service.WithdrawalCleanupService;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.RedisClient;
import jakarta.persistence.EntityManager;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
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
@EnabledIfEnvironmentVariable(named = "AUTH_RECOVERY_TEST_REDIS_URI", matches = ".+")
class WithdrawalFlowIntegrationTest {
    private static LocalContainerEntityManagerFactoryBean factory;
    private static JpaTransactionManager transactions;
    private static EntityManager entityManager;
    private static AccountRepository accounts;
    private static LoginCredentialRepository credentials;
    private static UserProfileRepository profiles;
    private static SocialAuthRepository socialAuths;
    private static RedisClient client;
    private final Clock clock = Clock.systemUTC();
    private final Argon2PasswordHashAdapter passwords = new Argon2PasswordHashAdapter();
    private final UUID account = UUID.randomUUID();
    private final LoginId loginId = new LoginId("w" + account.toString().replace("-", "").substring(0, 19));
    private final Email email = new Email(account + "@example.com");
    private final Set<Long> ids = new HashSet<>();
    private final Set<String> redisKeys = new HashSet<>();
    private final RefreshTokenGenerator tokens = new RefreshTokenGenerator(clock);
    private RedisSessionStoreAdapter sessions;
    private MysqlWithdrawalStoreAdapter store;
    private UUID session;
    private long databaseId;
    private Instant issuedAt = Instant.now();
    private static final String PASSWORD = "withdrawal-password-123";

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
        profiles = repositories.getRepository(UserProfileRepository.class);
        socialAuths = repositories.getRepository(SocialAuthRepository.class);
        client = RedisClient.create(uri.toString());
        client.setOptions(ClientOptions.builder().autoReconnect(false).build());
    }

    @AfterAll
    static void disconnect() {
        if (client != null) {
            client.shutdown();
        }
        if (factory != null) {
            factory.destroy();
        }
    }

    @BeforeEach
    void seed() {
        databaseId = seed(account, email.value(), loginId.value());
        sessions = new RedisSessionStoreAdapter(client);
        store = new MysqlWithdrawalStoreAdapter(accounts, credentials, profiles, socialAuths, transactions, clock);
        session = createSession(account);
    }

    @AfterEach
    void clean() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            for (long id : ids) {
                for (String table : List.of("user_profile", "login_credential")) {
                    entityManager.createNativeQuery("delete from " + table + " where account_id = :id")
                            .setParameter("id", id).executeUpdate();
                }
                entityManager.createNativeQuery("delete from account where id = :id")
                        .setParameter("id", id).executeUpdate();
            }
        });
        try (var connection = client.connect()) {
            if (!redisKeys.isEmpty()) {
                connection.sync().del(redisKeys.toArray(String[]::new));
            }
        }
    }

    @Test
    void anonymizesAtomicallyFreesIdentifiersAndKeepsNewSignupSeparate() {
        UUID other = UUID.randomUUID();
        UUID otherSession = createSession(other);
        service(sessions).withdraw("token", PASSWORD);
        var row = accountRow();
        assertEquals("WITHDRAWN", row[0]);
        assertEquals("deleted_" + account + "@deleted.invalid", row[1]);
        assertEquals("탈퇴한 회원", row[2]);
        assertEquals("", row[3]);
        assertEquals("성남시 분당구", row[4]);
        assertEquals("UNKNOWN", row[5]);
        assertEquals(LocalDate.of(2000, 1, 1), row[6]);
        assertNotNull(row[7]);
        assertFalse(accounts.existsByEmail(email.value()));
        assertTrue(credentials.findForLogin(loginId.value()).isEmpty());
        assertEquals(SessionStatus.SESSION_LOGGED_OUT, sessions.check(account, session));
        assertEquals(SessionStatus.ACTIVE, sessions.check(other, otherSession));
        var originalProfile = query("select nickname, user_type from user_profile where account_id = :id");
        assertEquals("탈퇴한 회원", originalProfile[0]);
        assertEquals("CAREGIVER", originalProfile[1]);
        var oldCredentials = query("select login_id, password_hash from login_credential where account_id = :id");
        assertEquals("deleted_" + account, oldCredentials[0]);
        assertNull(oldCredentials[1]);
        var newAccount = Account.newCaregiver(email, "새회원", "01011112222", Gender.UNKNOWN,
                LocalDate.of(2001, 1, 1), "서울특별시 강남구 상세주소");
        var result = new CaregiverAccountStoreAdapter(accounts, credentials, profiles, transactions)
                .save(newAccount, loginId, new Nickname("재가입테스트"), passwords.hash(PASSWORD));
        assertNotEquals(account.toString(), result.uuid());
        long newId = new TransactionTemplate(transactions).execute(status ->
                accounts.findByUuidForUpdate(result.uuid()).orElseThrow().id());
        ids.add(newId);
        var rejoined = accounts.findById(newId).orElseThrow();
        assertNotEquals(databaseId, rejoined.id());
        assertTrue(rejoined.activeForProfileSetup());
        assertTrue(store.pendingAfter(0, Long.MAX_VALUE, 100).stream()
                .anyMatch(item -> item.accountId().equals(account)));
        var cleanup = new WithdrawalCleanupService(store, id -> true);
        cleanup.retry();
        assertFalse(store.pendingAfter(0, Long.MAX_VALUE, 100).stream()
                .anyMatch(item -> item.accountId().equals(account)));
        assertTrue(accounts.findById(newId).orElseThrow().activeForProfileSetup());
    }

    @Test
    void myAccountLookupReturnsActiveAccountOnlyUntilWithdrawal() {
        var lookup = new MysqlMyAccountLookup(accounts);
        var found = lookup.findActive(account).orElseThrow();
        assertEquals(account, found.accountId());
        assertEquals(loginId.value(), found.loginId());
        assertEquals("홍길동", found.name());
        assertEquals(email.value(), found.email());
        assertEquals("UNKNOWN", found.gender());
        assertTrue(lookup.findActive(UUID.randomUUID()).isEmpty());
        service(sessions).withdraw("token", PASSWORD);
        assertTrue(lookup.findActive(account).isEmpty());
    }

    @Test
    void myAccountLookupReturnsNullLoginIdWithoutCredentialRow() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> entityManager
                .createNativeQuery("delete from login_credential where account_id = :id")
                .setParameter("id", databaseId).executeUpdate());
        var found = new MysqlMyAccountLookup(accounts).findActive(account).orElseThrow();
        assertNull(found.loginId());
        assertEquals(email.value(), found.email());
    }

    @Test
    void multipleWithdrawalsCanShareAnonymousNickname() {
        service(sessions).withdraw("token", PASSWORD);
        UUID second = UUID.randomUUID();
        seed(second, second + "@example.com", "x" + second.toString().replace("-", "").substring(0, 19));
        UUID secondSession = createSession(second);
        new WithdrawalService(token -> new Identity(second, secondSession, issuedAt), store, sessions, passwords,
                clock)
                .withdraw("token", PASSWORD);
        Number count = new TransactionTemplate(transactions).execute(status ->
                (Number) entityManager.createNativeQuery("select count(*) from user_profile where nickname = '탈퇴한 회원' "
                        + "and account_id in (:ids)").setParameter("ids", ids).getSingleResult());
        assertEquals(2L, count.longValue());
    }

    @Test
    void wrongPasswordAndMissingLocalCredentialsPreserveAllDataAndSession() {
        assertError(Error.INVALID_PASSWORD, () -> service(sessions).withdraw("token", "wrong"));
        assertActive();
        new TransactionTemplate(transactions).executeWithoutResult(status ->
                credentials.findByAccountIdForUpdate(databaseId).orElseThrow().updatePasswordHash(null));
        // A fresh session without a social link must not bypass the password.
        issuedAt = Instant.now();
        assertError(Error.INVALID_PASSWORD, () -> service(sessions).withdraw("token", null));
        assertEquals("ACTIVE", accountRow()[0]);
        assertEquals(SessionStatus.ACTIVE, sessions.check(account, session));
    }

    @Test
    void redisFailureRollsBackDatabaseAndKeepsCleanupUnscheduled() {
        var failing = spy(sessions);
        doThrow(new SessionStorePort.UnavailableException()).when(failing).revokeAll(account);
        assertError(Error.SERVICE_UNAVAILABLE, () -> service(failing).withdraw("token", PASSWORD));
        assertActive();
        assertFalse(store.pendingAfter(0, Long.MAX_VALUE, 100).stream()
                .anyMatch(item -> item.accountId().equals(account)));
    }

    @Test
    void databaseCommitFailureRollsBackAllPersonalDataButDoesNotRestoreEndedSession() {
        UUID collision = UUID.randomUUID();
        seed(collision, "deleted_" + account + "@deleted.invalid", "c" + loginId.value().substring(1));
        assertError(Error.SERVICE_UNAVAILABLE, () -> service(sessions).withdraw("token", PASSWORD));
        assertEquals("ACTIVE", accountRow()[0]);
        assertEquals(email.value(), accountRow()[1]);
        assertEquals("n" + account.toString().replace("-", "").substring(0, 8),
                query("select nickname, user_type from user_profile where account_id = :id")[0]);
        assertEquals(loginId.value(),
                query("select login_id, password_hash from login_credential where account_id = :id")[0]);
        assertEquals(SessionStatus.SESSION_LOGGED_OUT, sessions.check(account, session));
        assertFalse(store.pendingAfter(0, Long.MAX_VALUE, 100).stream()
                .anyMatch(item -> item.accountId().equals(account)));
    }

    @Test
    void eightConcurrentWithdrawalsCommitExactlyOnceAndDuplicatesAreRejected() throws Exception {
        var pool = Executors.newFixedThreadPool(8);
        var start = new CountDownLatch(1);
        try {
            var futures = new ArrayList<java.util.concurrent.Future<Boolean>>();
            for (int i = 0; i < 8; i++) {
                futures.add(pool.submit(() -> {
                    assertTrue(start.await(10, TimeUnit.SECONDS));
                    try {
                        service(sessions).withdraw("token", PASSWORD);
                        return true;
                    } catch (WithdrawalException exception) {
                        assertEquals(Error.AUTHENTICATION_REQUIRED, exception.error());
                        return false;
                    }
                }));
            }
            start.countDown();
            int successes = 0;
            for (var future : futures) {
                if (future.get(20, TimeUnit.SECONDS)) {
                    successes++;
                }
            }
            assertEquals(1, successes);
            assertError(Error.AUTHENTICATION_REQUIRED, () -> service(sessions).withdraw("token", PASSWORD));
        } finally {
            start.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void loginVerifiedBeforeWithdrawalCannotCreateSessionAfterWithdrawal() {
        var verifier = new LoginCredentialVerifier(new MysqlLoginCredentialLookup(credentials), passwords, passwords,
                (id, uuid) -> false);
        var verified = verifier.verify(loginId, PASSWORD).orElseThrow();
        service(sessions).withdraw("token", PASSWORD);
        UUID delayedSession = UUID.randomUUID();
        var token = tokens.generate();
        assertThrows(LoginFinalization.RejectedException.class, () ->
                new LoginFinalization(new MysqlLoginCredentialCommit(accounts, credentials, transactions), sessions)
                        .complete(verified, delayedSession, token));
        assertEquals(SessionStatus.SESSION_INVALID, sessions.check(account, delayedSession));
        assertTrue(verifier.verify(loginId, PASSWORD).isEmpty());
    }

    @Test
    void concurrentLoginHoldingAccountLockPreventsWithdrawalFromRevokingNewSession() throws Exception {
        var verified = new LoginCredentialVerifier(new MysqlLoginCredentialLookup(credentials), passwords, passwords,
                (id, uuid) -> false).verify(loginId, PASSWORD).orElseThrow();
        var commit = new MysqlLoginCredentialCommit(accounts, credentials, transactions);
        var loginLocked = new CountDownLatch(1);
        var releaseLogin = new CountDownLatch(1);
        UUID replacementSession = UUID.randomUUID();
        var replacement = tokens.generate();
        redisKeys.addAll(List.of("auth:session:state:" + replacementSession,
                "auth:session:refresh:" + replacement.hash()));
        var pool = Executors.newFixedThreadPool(2);
        try {
            var login = pool.submit(() -> commit.createSessionIfCurrent(new CommitRequest(databaseId, account,
                    verified.verifiedPasswordHash(), null), () -> {
                        loginLocked.countDown();
                        try {
                            assertTrue(releaseLogin.await(10, TimeUnit.SECONDS));
                        } catch (InterruptedException exception) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException(exception);
                        }
                        return sessions.create(account, replacementSession, replacement.hash(),
                                replacement.expiresAt());
                    }));
            assertTrue(loginLocked.await(10, TimeUnit.SECONDS));
            var withdrawal = pool.submit(() -> assertThrows(WithdrawalException.class,
                    () -> service(sessions).withdraw("token", PASSWORD)).error());
            assertThrows(java.util.concurrent.TimeoutException.class,
                    () -> withdrawal.get(250, TimeUnit.MILLISECONDS));
            releaseLogin.countDown();
            assertEquals(java.util.Optional.of(true), login.get(10, TimeUnit.SECONDS));
            assertEquals(Error.AUTHENTICATION_REQUIRED, withdrawal.get(10, TimeUnit.SECONDS));
            assertEquals("ACTIVE", accountRow()[0]);
            assertEquals(SessionStatus.ACTIVE, sessions.check(account, replacementSession));
        } finally {
            releaseLogin.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void profileSetupRetryAfterWithdrawalCannotRecreateOldMemberProfile() {
        service(sessions).withdraw("token", PASSWORD);
        var member = mock(com.kjh.auth.signup.application.port.out.MemberProfilePort.class);
        new com.kjh.auth.signup.application.service.MemberProfileSetupService(
                new ProfileSetupStoreAdapter(accounts, credentials, profiles, transactions), member, passwords)
                .retry(account.toString());
        verifyNoInteractions(member);
    }

    private WithdrawalService service(SessionStorePort sessionStore) {
        return new WithdrawalService(token -> new Identity(account, session, issuedAt), store, sessionStore, passwords,
                clock);
    }

    private long seed(UUID uuid, String addressEmail, String id) {
        long saved = new TransactionTemplate(transactions).execute(status -> {
            var entity = new AccountEntity(uuid.toString(), addressEmail, "ACTIVE", "홍길동", "01000000000",
                    "UNKNOWN", LocalDate.of(2000, 1, 1), "경기도 성남시 분당구 판교로 1 101동 202호", true);
            entity.updateProfileSetupStatus(ProfileSetupStatus.COMPLETED);
            entityManager.persist(entity);
            entityManager.persist(new LoginCredentialEntity(entity, id, passwords.hash(PASSWORD)));
            entityManager.persist(new UserProfileEntity(entity, "n" + uuid.toString().replace("-", "").substring(0, 8),
                    "CAREGIVER"));
            entityManager.flush();
            return entity.id();
        });
        ids.add(saved);
        return saved;
    }

    private UUID createSession(UUID uuid) {
        UUID sid = UUID.randomUUID();
        var token = tokens.generate();
        sessions.create(uuid, sid, token.hash(), token.expiresAt());
        redisKeys.addAll(List.of("auth:session:account:" + uuid, "auth:session:state:" + sid,
                "auth:session:refresh:" + token.hash()));
        return sid;
    }

    private Object[] accountRow() {
        return query("select status, email, name, phone_number, address, gender, birth_date, deleted_at "
                + "from account where id = :id");
    }

    private Object[] query(String sql) {
        return new TransactionTemplate(transactions).execute(status -> (Object[]) entityManager.createNativeQuery(sql)
                .setParameter("id", databaseId).getSingleResult());
    }

    private void assertActive() {
        assertEquals("ACTIVE", accountRow()[0]);
        assertEquals(email.value(), accountRow()[1]);
        assertEquals(SessionStatus.ACTIVE, sessions.check(account, session));
    }

    private static void assertError(Error error, Runnable operation) {
        assertEquals(error, assertThrows(WithdrawalException.class, operation::run).error());
    }
}
