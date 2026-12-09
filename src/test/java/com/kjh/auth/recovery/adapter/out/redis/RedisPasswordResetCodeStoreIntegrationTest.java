package com.kjh.auth.recovery.adapter.out.redis;

import static org.junit.jupiter.api.Assertions.*;

import com.kjh.auth.account.domain.Email;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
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
        redis.delete(List.of(key("pending"), key("code")));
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

    private String key(String type) throws Exception {
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(email.value().getBytes(StandardCharsets.US_ASCII)));
        return "auth:{password-reset}:" + type + ":" + hash;
    }
}
