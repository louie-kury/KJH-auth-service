package com.kjh.auth.recovery.adapter.out.redis;

import static org.junit.jupiter.api.Assertions.*;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.LoginId;
import com.kjh.auth.recovery.application.port.out.PasswordResetCodeStore.Grant;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException;
import com.kjh.auth.recovery.application.service.PasswordResetSecrets;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

@EnabledIfEnvironmentVariable(named = "AUTH_RECOVERY_TEST_REDIS_URI", matches = ".+")
class RedisPasswordResetCodeStoreIntegrationTest {
    private static LettuceConnectionFactory connection;
    private static StringRedisTemplate redis;
    private static RedisPasswordResetCodeStore store;
    private final Email email = new Email(UUID.randomUUID() + "@example.com");
    private final Set<String> tokenKeys = java.util.concurrent.ConcurrentHashMap.newKeySet();

    @BeforeAll
    static void connect() {
        URI uri = URI.create(System.getenv("AUTH_RECOVERY_TEST_REDIS_URI"));
        if (!"redis".equals(uri.getScheme()) || !Set.of("localhost", "127.0.0.1").contains(uri.getHost())
                || uri.getPort() < 1 || !"/15".equals(uri.getPath()) || uri.getUserInfo() != null) {
            throw new IllegalArgumentException("Use local dedicated test Redis database 15");
        }
        var configuration = new RedisStandaloneConfiguration(uri.getHost(), uri.getPort());
        configuration.setDatabase(15);
        connection = new LettuceConnectionFactory(configuration);
        connection.afterPropertiesSet();
        connection.start();
        redis = new StringRedisTemplate(connection);
        redis.afterPropertiesSet();
        store = new RedisPasswordResetCodeStore(redis);
    }

    @AfterAll
    static void disconnect() {
        if (connection != null) {
            connection.destroy();
        }
    }

    @AfterEach
    void clean() throws Exception {
        redis.delete(List.of(key("pending"), key("code"), key("code") + ":attempts", key("code") + ":grant"));
        if (!tokenKeys.isEmpty()) {
            redis.delete(tokenKeys);
        }
    }

    @Test
    void codeActivatesOnlyAfterDeliveryAndHasFiveMinuteTtl() throws Exception {
        assertTrue(store.reserve(email, "issuance-1", "digest-1"));
        assertFalse(redis.hasKey(key("code")));
        assertFalse(store.activate(email, "other-issuance", "digest-1"));
        assertTrue(store.activate(email, "issuance-1", "digest-1"));
        assertEquals("digest-1", redis.opsForHash().get(key("code"), "digest"));
        assertTrue(redis.getExpire(key("code")) > 290);
        assertTrue(redis.getExpire(key("code")) <= 300);
        assertFalse(redis.hasKey(key("pending")));
        assertFalse(store.reserve(email, "issuance-2", "digest-1"));
    }

    @Test
    void failedDeliveryPreservesPreviousCodeAndOldRequestCannotCancelReplacement() throws Exception {
        store.reserve(email, "issuance-1", "digest-1");
        store.activate(email, "issuance-1", "digest-1");
        assertTrue(store.reserve(email, "issuance-2", "digest-2"));
        store.cancel(email, "issuance-1");
        assertEquals("issuance-2", redis.opsForValue().get(key("pending")));
        store.cancel(email, "issuance-2");
        assertEquals("digest-1", redis.opsForHash().get(key("code"), "digest"));
        assertFalse(redis.hasKey(key("pending")));
    }

    @Test
    void expiredReservationCannotActivateCode() throws Exception {
        store.reserve(email, "issuance-1", "digest-1");
        redis.expire(key("pending"), Duration.ZERO);
        assertFalse(store.activate(email, "issuance-1", "digest-1"));
        assertFalse(redis.hasKey(key("code")));
    }

    @Test
    void verificationConsumesCodeAndStoresOnlyHashedTokenWithFiveMinuteGrant() throws Exception {
        activate("digest-1");
        String token = new PasswordResetSecrets(java.util.Base64.getEncoder().encodeToString(new byte[32])).newToken();
        String hash = PasswordResetSecrets.tokenDigest(token);
        assertTrue(verify("digest-1", hash));
        String tokenKey = "auth:{password-reset}:token:" + hash;
        assertEquals("guardian1", redis.opsForHash().get(tokenKey, "loginId"));
        assertEquals(email.value(), redis.opsForHash().get(tokenKey, "email"));
        assertTrue(redis.getExpire(tokenKey) > 290 && redis.getExpire(tokenKey) <= 300);
        assertFalse(redis.hasKey("auth:{password-reset}:token:" + token));
        assertFalse(redis.hasKey(key("code")));
        assertFalse(verify("digest-1", "b".repeat(64)));
    }

    @Test
    void fiveWrongCodesDestroyCodeAndTenFailuresLimitEmail() {
        activate("digest-1");
        for (int attempt = 0; attempt < 5; attempt++) {
            assertFalse(verify("wrong", "a".repeat(64)));
        }
        assertFalse(verify("digest-1", "a".repeat(64)));
        for (int attempt = 0; attempt < 4; attempt++) {
            assertFalse(verify("wrong", "a".repeat(64)));
        }
        var error = assertThrows(LoginIdRecoveryException.class, () -> verify("wrong", "a".repeat(64)));
        assertEquals(LoginIdRecoveryException.Error.RATE_LIMITED, error.error());
        assertTrue(error.retryAfterSeconds() > 0);
    }

    @Test
    void expiredCodeCannotCreateGrant() throws Exception {
        activate("digest-1");
        redis.expire(key("code"), Duration.ZERO);
        assertFalse(verify("digest-1", "a".repeat(64)));
        assertFalse(redis.hasKey("auth:{password-reset}:token:" + "a".repeat(64)));
    }

    @Test
    void nextSuccessfulVerificationRevokesPreviousGrant() {
        activate("digest-1");
        assertTrue(verify("digest-1", "a".repeat(64)));
        activate("digest-2");
        assertTrue(verify("digest-2", "b".repeat(64)));
        assertFalse(redis.hasKey("auth:{password-reset}:token:" + "a".repeat(64)));
        assertTrue(redis.hasKey("auth:{password-reset}:token:" + "b".repeat(64)));
    }

    @Test
    void consumingGrantAlsoClearsOutstandingCodeAndCannotBeRepeated() throws Exception {
        activate("digest-1");
        String hash = "a".repeat(64);
        assertTrue(verify("digest-1", hash));
        Grant grant = store.findGrant(hash).orElseThrow();
        activate("digest-2");
        assertTrue(store.consumeGrant(hash, grant));
        assertTrue(store.findGrant(hash).isEmpty());
        assertFalse(store.consumeGrant(hash, grant));
        assertFalse(redis.hasKey(key("code")));
        assertFalse(redis.hasKey(key("pending")));
        assertFalse(redis.hasKey(key("code") + ":grant"));
    }

    @Test
    void expiredOrMismatchedGrantCannotBeConsumed() {
        activate("digest-1");
        String hash = "a".repeat(64);
        assertTrue(verify("digest-1", hash));
        Grant grant = store.findGrant(hash).orElseThrow();
        assertFalse(store.consumeGrant(hash, new Grant(UUID.randomUUID(), grant.loginId(), grant.email())));
        assertTrue(store.findGrant(hash).isPresent());
        redis.expire("auth:{password-reset}:token:" + hash, Duration.ZERO);
        assertTrue(store.findGrant(hash).isEmpty());
        assertFalse(store.consumeGrant(hash, grant));
    }

    @Test
    void concurrentVerificationIssuesExactlyOneGrant() throws Exception {
        activate("digest-1");
        var pool = Executors.newFixedThreadPool(8);
        var ready = new CountDownLatch(8);
        var start = new CountDownLatch(1);
        var tasks = new ArrayList<Callable<Boolean>>();
        for (int index = 0; index < 8; index++) {
            String hash = PasswordResetSecrets.tokenDigest("test-token-" + index);
            tasks.add(() -> {
                ready.countDown();
                assertTrue(start.await(5, java.util.concurrent.TimeUnit.SECONDS));
                return verify("digest-1", hash);
            });
        }
        try {
            var futures = tasks.stream().map(pool::submit).toList();
            assertTrue(ready.await(5, java.util.concurrent.TimeUnit.SECONDS));
            start.countDown();
            int successes = 0;
            for (var result : futures) {
                if (result.get(10, java.util.concurrent.TimeUnit.SECONDS)) {
                    successes++;
                }
            }
            assertEquals(1, successes);
        } finally {
            start.countDown();
            pool.shutdownNow();
        }
    }

    private void activate(String digest) {
        String issuance = UUID.randomUUID().toString();
        assertTrue(store.reserve(email, issuance, digest));
        assertTrue(store.activate(email, issuance, digest));
    }

    private boolean verify(String digest, String tokenHash) {
        tokenKeys.add("auth:{password-reset}:token:" + tokenHash);
        return store.verify(digest, tokenHash, new Grant(new UUID(1, 1), new LoginId("guardian1"), email));
    }

    private String key(String type) throws Exception {
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(email.value().getBytes(StandardCharsets.US_ASCII)));
        return "auth:{password-reset}:" + type + ":" + hash;
    }
}
