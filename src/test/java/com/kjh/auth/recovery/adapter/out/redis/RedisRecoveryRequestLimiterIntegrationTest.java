package com.kjh.auth.recovery.adapter.out.redis;

import static org.junit.jupiter.api.Assertions.*;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException.Error;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

@EnabledIfEnvironmentVariable(named = "AUTH_RECOVERY_TEST_REDIS_URI", matches = ".+")
class RedisRecoveryRequestLimiterIntegrationTest {
    private static final String GLOBAL = "auth:recovery:login-id:global";
    private static LettuceConnectionFactory connection;
    private static StringRedisTemplate redis;
    private static RedisRecoveryRequestLimiter limiter;
    private final Set<String> keys = new HashSet<>();
    private final Email email = new Email(UUID.randomUUID() + "@example.com");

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
        limiter = new RedisRecoveryRequestLimiter(redis);
    }

    @AfterAll
    static void disconnect() {
        if (connection != null) {
            connection.destroy();
        }
    }

    @BeforeEach
    void resetGlobal() {
        keys.add(GLOBAL);
        redis.delete(GLOBAL);
    }

    @AfterEach
    void cleanTestKeys() {
        redis.delete(keys);
    }

    @Test
    void emailCooldownRejectsJustBeforeAndAllowsAtSixtySeconds() throws Exception {
        String key = emailKey();
        seed(key, now() - 55_000);
        var error = limited(() -> limiter.countEmailRequest(email));
        assertTrue(error.retryAfterSeconds() >= 1 && error.retryAfterSeconds() <= 5);
        assertEquals(1L, redis.opsForZSet().size(key));
        seed(key, now() - 60_000);
        assertDoesNotThrow(() -> limiter.countEmailRequest(email));
        assertEquals(2L, redis.opsForZSet().size(key));
        assertTtl(key, 3_600_000);
    }

    @Test
    void emailFifthRequestIsAllowedButSixthWaitsForHourlyBoundary() throws Exception {
        String key = emailKey();
        long now = now();
        seed(key, now - 240_000, now - 180_000, now - 120_000, now - 60_000);
        limiter.countEmailRequest(email);
        assertEquals(5L, redis.opsForZSet().size(key));
        limited(() -> limiter.countEmailRequest(email));
        assertEquals(5L, redis.opsForZSet().size(key));

        now = now();
        seed(key, now - 3_595_000, now - 240_000, now - 180_000, now - 120_000, now - 60_000);
        var error = limited(() -> limiter.countEmailRequest(email));
        assertTrue(error.retryAfterSeconds() >= 1 && error.retryAfterSeconds() <= 5);
        seed(key, now() - 3_600_000, now - 240_000, now - 180_000, now - 120_000, now - 60_000);
        limiter.countEmailRequest(email);
        assertEquals(5L, redis.opsForZSet().size(key));
    }

    @Test
    void expiredEmailKeyRestartsAllowance() throws Exception {
        String key = emailKey();
        limiter.countEmailRequest(email);
        limited(() -> limiter.countEmailRequest(email));
        assertTtl(key, 3_600_000);
        // Shorten only this test key's TTL instead of waiting an hour.
        redis.expire(key, Duration.ofMillis(50));
        long deadline = System.nanoTime() + Duration.ofSeconds(2).toNanos();
        while (Boolean.TRUE.equals(redis.hasKey(key)) && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertFalse(redis.hasKey(key));
        limiter.countEmailRequest(email);
        assertEquals(1L, redis.opsForZSet().size(key));
        assertTtl(key, 3_600_000);
    }

    @Test
    void globalLimitAllows100ThenRejectsAndRecoversAtMinuteBoundary() {
        for (int i = 0; i < 100; i++) {
            limiter.countGlobalRequest();
        }
        limited(limiter::countGlobalRequest);
        assertEquals(100L, redis.opsForZSet().size(GLOBAL));
        assertTtl(GLOBAL, 60_000);
        long now = now();
        long[] scores = new long[100];
        java.util.Arrays.fill(scores, now - 55_000);
        seed(GLOBAL, scores);
        assertTrue(limited(limiter::countGlobalRequest).retryAfterSeconds() <= 5);
        java.util.Arrays.fill(scores, now() - 60_000);
        seed(GLOBAL, scores);
        limiter.countGlobalRequest();
        assertEquals(1L, redis.opsForZSet().size(GLOBAL));
    }

    @Test
    void concurrentRequestsToSameEmailAllowExactlyOne() throws Exception {
        String key = emailKey();
        assertEquals(1, concurrently(8, () -> limiter.countEmailRequest(email)));
        assertEquals(1L, redis.opsForZSet().size(key));
        assertTtl(key, 3_600_000);
    }

    @Test
    void concurrentGlobalRequestsNeverExceed100() throws Exception {
        assertEquals(100, concurrently(120, limiter::countGlobalRequest));
        assertEquals(100L, redis.opsForZSet().size(GLOBAL));
    }

    @Test
    void normalizationSharesEmailLimitAndDoesNotConsumeGlobalAllowance() throws Exception {
        emailKey();
        limiter.countEmailRequest(email);
        limited(() -> limiter.countEmailRequest(new Email(" " + email.value().toUpperCase(java.util.Locale.ROOT) + " ")));
        assertFalse(redis.hasKey(GLOBAL));
    }

    private String emailKey() throws Exception {
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(email.value().getBytes(StandardCharsets.US_ASCII)));
        String key = "auth:recovery:login-id:email:" + hash;
        keys.add(key);
        return key;
    }

    private static long now() {
        return redis.execute(RedisScript.of("local t = redis.call('TIME'); "
                + "return tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)", Long.class), List.of());
    }

    private static void seed(String key, long... scores) {
        redis.delete(key);
        for (int i = 0; i < scores.length; i++) {
            redis.opsForZSet().add(key, "fixture-" + i, scores[i]);
        }
        redis.expire(key, Duration.ofHours(1));
    }

    private static LoginIdRecoveryException limited(Runnable request) {
        var error = assertThrows(LoginIdRecoveryException.class, request::run);
        assertEquals(Error.RATE_LIMITED, error.error());
        assertTrue(error.retryAfterSeconds() > 0);
        return error;
    }

    private static void assertTtl(String key, long window) {
        Long ttl = redis.getExpire(key, TimeUnit.MILLISECONDS);
        assertNotNull(ttl);
        assertTrue(ttl > window - 5_000 && ttl <= window, "TTL must match the request window");
    }

    private static int concurrently(int count, Runnable request) throws Exception {
        var executor = Executors.newFixedThreadPool(8);
        var start = new CountDownLatch(1);
        try {
            var futures = new ArrayList<java.util.concurrent.Future<Boolean>>();
            Callable<Boolean> call = () -> {
                start.await();
                try {
                    request.run();
                    return true;
                } catch (LoginIdRecoveryException exception) {
                    assertEquals(Error.RATE_LIMITED, exception.error());
                    return false;
                }
            };
            for (int i = 0; i < count; i++) {
                futures.add(executor.submit(call));
            }
            start.countDown();
            int allowed = 0;
            for (var future : futures) {
                if (future.get(10, TimeUnit.SECONDS)) {
                    allowed++;
                }
            }
            return allowed;
        } finally {
            executor.shutdownNow();
        }
    }
}
