package com.kjh.auth.login.adapter.out.redis;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.kjh.auth.login.application.port.out.BffSessionStorePort;
import com.kjh.auth.login.application.service.RefreshTokenGenerator;
import com.kjh.auth.login.domain.BffSession;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import tools.jackson.databind.ObjectMapper;

@EnabledIfEnvironmentVariable(named = "AUTH_SESSION_TEST_REDIS_URI", matches = ".+")
class RedisBffSessionStoreAdapterTest {
    private static RedisClient redis;
    private static RedisBffSessionStoreAdapter storage;
    private final List<String> ownKeys = new ArrayList<>();

    @BeforeAll
    static void connect() {
        redis = RedisClient.create(System.getenv("AUTH_SESSION_TEST_REDIS_URI"));
        redis.setOptions(ClientOptions.builder().autoReconnect(false).build());
        storage = new RedisBffSessionStoreAdapter(redis, new ObjectMapper());
    }

    @AfterEach
    void cleanOnlyOwnedKeys() {
        try (var connection = redis.connect()) {
            for (String key : ownKeys) {
                connection.sync().del(key);
            }
        }
    }

    @AfterAll
    static void close() {
        redis.shutdown();
    }

    @Test
    void preservesJsonShapeHashedKeyAbsoluteExpirationAndIdempotentDeletion() {
        String id = UUID.randomUUID().toString();
        String hash = RefreshTokenGenerator.hash(id);
        String key = ownKey(hash);
        var original = session(Instant.now().plusSeconds(600).getEpochSecond(), "original");
        assertTrue(storage.create(hash, original));
        assertEquals(original, storage.read(hash).orElseThrow());
        assertFalse(storage.create(hash, session(original.expiresAt() + 100, "replacement")));
        assertEquals(original, storage.read(hash).orElseThrow());
        try (var connection = redis.connect()) {
            assertEquals(original.expiresAt(), connection.sync().expiretime(key));
            assertEquals(0L, connection.sync().exists("louie:bff:session:" + id));
            var saved = new ObjectMapper().readTree(connection.sync().get(key));
            assertEquals("original", saved.get("accessToken").asString());
            assertEquals(original.user().id().toString(), saved.get("user").get("id").asString());
        }
        storage.delete(hash);
        storage.delete(hash);
        assertTrue(storage.read(hash).isEmpty());
    }

    @Test
    void rejectsAlreadyExpiredSessionsAndReportsCorruptStorageAsUnavailable() {
        String hash = RefreshTokenGenerator.hash(UUID.randomUUID().toString());
        String key = ownKey(hash);
        assertFalse(storage.create(hash, session(Instant.now().minusSeconds(1).getEpochSecond(), "expired")));
        assertTrue(storage.read(hash).isEmpty());
        try (var connection = redis.connect()) {
            for (String corrupt : new String[]{"not-json", "null", "{}"}) {
                connection.sync().set(key, corrupt);
                assertThrows(BffSessionStorePort.UnavailableException.class, () -> storage.read(hash));
            }
        }
    }

    @Test
    void concurrentCreationHasOneWinnerWithoutOverwritingItsPayload() throws Exception {
        String hash = RefreshTokenGenerator.hash(UUID.randomUUID().toString());
        ownKey(hash);
        long expiresAt = Instant.now().plusSeconds(600).getEpochSecond();
        var first = session(expiresAt, "first");
        var second = session(expiresAt, "second");
        var pool = Executors.newFixedThreadPool(2);
        try {
            List<Callable<Boolean>> attempts = List.of(() -> storage.create(hash, first),
                    () -> storage.create(hash, second));
            var results = pool.invokeAll(attempts);
            boolean firstWon = results.get(0).get();
            assertNotEquals(firstWon, results.get(1).get());
            assertEquals(firstWon ? first : second, storage.read(hash).orElseThrow());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void connectionFailureNeverBecomesSuccessOrMissingSession() {
        var offline = mock(RedisClient.class);
        when(offline.connect()).thenThrow(new RedisException("test-only failure"));
        var unavailable = new RedisBffSessionStoreAdapter(offline, new ObjectMapper());
        String hash = RefreshTokenGenerator.hash("id");
        assertThrows(BffSessionStorePort.UnavailableException.class,
                () -> unavailable.create(hash, session(Instant.now().plusSeconds(600).getEpochSecond(), "access")));
        assertThrows(BffSessionStorePort.UnavailableException.class, () -> unavailable.read(hash));
        assertThrows(BffSessionStorePort.UnavailableException.class, () -> unavailable.delete(hash));
    }

    private String ownKey(String hash) {
        String key = "louie:bff:session:" + hash;
        ownKeys.add(key);
        return key;
    }

    private static BffSession session(long expiresAt, String accessToken) {
        return new BffSession(accessToken, "A".repeat(43), expiresAt,
                new BffSession.User(UUID.randomUUID(), "test@example.test", "회원", ""));
    }
}
