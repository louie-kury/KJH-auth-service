package com.kjh.auth.login.adapter.out.redis;

import static org.junit.jupiter.api.Assertions.*;

import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.application.service.RefreshTokenGenerator;
import com.kjh.auth.login.domain.SessionStatus;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.RedisClient;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

@EnabledIfEnvironmentVariable(named = "AUTH_SESSION_TEST_REDIS_URI", matches = ".+")
class RedisSessionStoreAdapterTest {
    private static RedisClient redis;
    private static RedisSessionStoreAdapter sessions;
    private final RefreshTokenGenerator tokens = new RefreshTokenGenerator(Clock.systemUTC());

    @BeforeAll
    static void connect() {
        redis = RedisClient.create(System.getenv("AUTH_SESSION_TEST_REDIS_URI"));
        redis.setOptions(ClientOptions.builder().autoReconnect(false).build());
        sessions = new RedisSessionStoreAdapter(redis);
    }

    @AfterAll
    static void close() {
        redis.shutdown();
    }

    @Test
    void createsSessionAndBindsOnlyHashWithOriginalExpiration() {
        UUID account = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        var token = tokens.generate();
        assertFalse(sessions.create(account, session, token.hash(), token.expiresAt()));
        assertEquals(SessionStatus.ACTIVE, sessions.check(account, session));
        assertEquals(SessionStatus.SESSION_INVALID, sessions.check(UUID.randomUUID(), session));
        try (var connection = redis.connect()) {
            var commands = connection.sync();
            assertEquals(session.toString(), commands.get("auth:session:refresh:" + token.hash()));
            assertFalse(commands.exists("auth:session:refresh:" + token.value()) > 0);
            assertEquals(token.expiresAt().toEpochMilli(), commands.pexpiretime("auth:session:state:" + session));
            assertEquals(token.expiresAt().toEpochMilli(),
                    commands.pexpiretime("auth:session:refresh:" + token.hash()));
        }
    }

    @Test
    void revokeAllEndsCurrentAndPreservesInactiveHistoryOtherAccountsAndExpiration() {
        UUID account = UUID.randomUUID();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID otherAccount = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        var oldToken = tokens.generate();
        var currentToken = tokens.generate();
        sessions.create(account, first, oldToken.hash(), oldToken.expiresAt());
        sessions.create(account, second, currentToken.hash(), currentToken.expiresAt());
        var otherToken = tokens.generate();
        sessions.create(otherAccount, other, otherToken.hash(), otherToken.expiresAt());
        sessions.revokeAll(account);
        sessions.revokeAll(account);
        assertEquals(SessionStatus.SESSION_REPLACED, sessions.check(account, first));
        assertEquals(SessionStatus.SESSION_LOGGED_OUT, sessions.check(account, second));
        assertEquals(SessionStatus.ACTIVE, sessions.check(otherAccount, other));
        try (var connection = redis.connect()) {
            assertEquals(currentToken.expiresAt().toEpochMilli(),
                    connection.sync().pexpiretime("auth:session:state:" + second));
            assertEquals(currentToken.expiresAt().toEpochMilli(),
                    connection.sync().pexpiretime("auth:session:refresh:" + currentToken.hash()));
        }
    }

    @Test
    void logoutIsIdempotentAndRetainsHashAndReasonWithoutExtendingExpiration() {
        UUID account = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        var token = tokens.generate();
        sessions.create(account, session, token.hash(), token.expiresAt());
        sessions.logout(token.hash());
        sessions.logout(token.hash());
        sessions.logout(tokens.generate().hash());
        assertEquals(SessionStatus.SESSION_LOGGED_OUT, sessions.check(account, session));
        try (var connection = redis.connect()) {
            assertNull(connection.sync().get("auth:session:account:" + account));
            assertEquals(token.expiresAt().toEpochMilli(),
                    connection.sync().pexpiretime("auth:session:state:" + session));
            assertEquals(session.toString(), connection.sync().get("auth:session:refresh:" + token.hash()));
        }
    }

    @Test
    void oldTokenCannotEndNewSessionOrOverwriteReplacementReason() {
        UUID account = UUID.randomUUID();
        UUID oldSession = UUID.randomUUID();
        UUID newSession = UUID.randomUUID();
        var oldToken = tokens.generate();
        var newToken = tokens.generate();
        sessions.create(account, oldSession, oldToken.hash(), oldToken.expiresAt());
        assertTrue(sessions.create(account, newSession, newToken.hash(), newToken.expiresAt()));
        sessions.logout(oldToken.hash());
        assertEquals(SessionStatus.SESSION_REPLACED, sessions.check(account, oldSession));
        assertEquals(SessionStatus.ACTIVE, sessions.check(account, newSession));
    }

    @Test
    void conflictingHashDoesNotReplaceCurrentSessionOrChangeExpiration() {
        UUID account = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        var token = tokens.generate();
        sessions.create(account, session, token.hash(), token.expiresAt());
        assertThrows(SessionStorePort.UnavailableException.class,
                () -> sessions.create(account, UUID.randomUUID(), token.hash(), token.expiresAt().plusSeconds(60)));
        assertEquals(SessionStatus.ACTIVE, sessions.check(account, session));
    }

    @Test
    void expiredAndMissingSessionsFailClosed() {
        UUID account = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        var token = tokens.generate();
        assertThrows(SessionStorePort.UnavailableException.class,
                () -> sessions.create(account, session, token.hash(), Instant.now().minusSeconds(1)));
        assertEquals(SessionStatus.SESSION_INVALID, sessions.check(account, session));
        sessions.create(account, session, token.hash(), token.expiresAt());
        try (var connection = redis.connect()) {
            connection.sync().hset("auth:session:state:" + session, "expiresAt", "1");
        }
        assertEquals(SessionStatus.SESSION_EXPIRED, sessions.check(account, session));
        sessions.logout(token.hash());
        assertEquals(SessionStatus.SESSION_EXPIRED, sessions.check(account, session));
    }

    @Test
    void concurrentLoginsLeaveExactlyOneActiveSession() throws Exception {
        UUID account = UUID.randomUUID();
        List<UUID> ids = new ArrayList<>();
        List<Callable<Boolean>> requests = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            UUID id = UUID.randomUUID();
            var token = tokens.generate();
            ids.add(id);
            requests.add(() -> sessions.create(account, id, token.hash(), token.expiresAt()));
        }
        var executor = Executors.newFixedThreadPool(8);
        try {
            long replaced = 0;
            for (var result : executor.invokeAll(requests)) {
                if (result.get()) {
                    replaced++;
                }
            }
            assertEquals(7, replaced);
            assertEquals(1, ids.stream().filter(id -> sessions.check(account, id) == SessionStatus.ACTIVE).count());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void racingOldLogoutWithNewLoginNeverEndsNewSession() throws Exception {
        for (int i = 0; i < 10; i++) {
            UUID account = UUID.randomUUID();
            UUID oldSession = UUID.randomUUID();
            UUID newSession = UUID.randomUUID();
            var oldToken = tokens.generate();
            var newToken = tokens.generate();
            sessions.create(account, oldSession, oldToken.hash(), oldToken.expiresAt());
            var executor = Executors.newFixedThreadPool(2);
            try {
                var logout = executor.submit(() -> sessions.logout(oldToken.hash()));
                var login = executor.submit(() -> sessions.create(account, newSession,
                        newToken.hash(), newToken.expiresAt()));
                logout.get();
                login.get();
                assertEquals(SessionStatus.ACTIVE, sessions.check(account, newSession));
                assertNotEquals(SessionStatus.ACTIVE, sessions.check(account, oldSession));
            } finally {
                executor.shutdownNow();
            }
        }
    }

    @Test
    void rotateReplacesCurrentTokenAndKeepsSessionAndExpiration() {
        UUID account = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        var first = tokens.generate();
        var second = tokens.generate();
        sessions.create(account, session, first.hash(), first.expiresAt());
        assertEquals(new SessionStorePort.StoredSession(account, session,
                        first.expiresAt().truncatedTo(ChronoUnit.MILLIS)),
                sessions.find(first.hash()).orElseThrow());
        assertEquals(SessionStatus.ACTIVE, sessions.rotate(first.hash(), second.hash()));
        assertEquals(SessionStatus.ACTIVE, sessions.check(account, session));
        assertEquals(session, sessions.find(second.hash()).orElseThrow().sessionId());
        try (var connection = redis.connect()) {
            var commands = connection.sync();
            assertEquals(second.hash(), commands.hget("auth:session:state:" + session, "refreshHash"));
            assertEquals(first.expiresAt().toEpochMilli(),
                    commands.pexpiretime("auth:session:refresh:" + second.hash()));
            assertTrue(commands.exists("auth:session:refresh:" + first.hash()) > 0);
        }
    }

    @Test
    void reusedTokenEndsActiveSessionAsCompromised() {
        UUID account = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        var first = tokens.generate();
        var second = tokens.generate();
        sessions.create(account, session, first.hash(), first.expiresAt());
        sessions.rotate(first.hash(), second.hash());
        assertEquals(SessionStatus.SESSION_COMPROMISED, sessions.rotate(first.hash(), tokens.generate().hash()));
        assertEquals(SessionStatus.SESSION_COMPROMISED, sessions.check(account, session));
        assertEquals(SessionStatus.SESSION_COMPROMISED, sessions.rotate(second.hash(), tokens.generate().hash()));
        try (var connection = redis.connect()) {
            assertEquals(0, connection.sync().exists("auth:session:account:" + account));
        }
    }

    @Test
    void inactiveOrMissingSessionIsRejectedWithoutChangingReason() {
        UUID account = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        var token = tokens.generate();
        sessions.create(account, session, token.hash(), token.expiresAt());
        sessions.logout(token.hash());
        assertEquals(SessionStatus.SESSION_LOGGED_OUT, sessions.rotate(token.hash(), tokens.generate().hash()));
        assertEquals(SessionStatus.SESSION_LOGGED_OUT, sessions.check(account, session));
        String unknown = tokens.generate().hash();
        assertTrue(sessions.find(unknown).isEmpty());
        assertEquals(SessionStatus.SESSION_INVALID, sessions.rotate(unknown, tokens.generate().hash()));
    }

    @Test
    void sessionCreatedBeforeRotationTreatsItsTokenAsCurrent() {
        UUID account = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        var token = tokens.generate();
        sessions.create(account, session, token.hash(), token.expiresAt());
        try (var connection = redis.connect()) {
            connection.sync().hdel("auth:session:state:" + session, "refreshHash");
        }
        assertEquals(SessionStatus.ACTIVE, sessions.rotate(token.hash(), tokens.generate().hash()));
        assertEquals(SessionStatus.SESSION_COMPROMISED, sessions.rotate(token.hash(), tokens.generate().hash()));
    }

    @Test
    void concurrentRefreshWithSameTokenRotatesOnceAndCompromisesSession() throws Exception {
        UUID account = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        var token = tokens.generate();
        sessions.create(account, session, token.hash(), token.expiresAt());
        List<Callable<SessionStatus>> requests = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            String next = tokens.generate().hash();
            requests.add(() -> sessions.rotate(token.hash(), next));
        }
        var executor = Executors.newFixedThreadPool(8);
        try {
            long rotated = 0;
            for (var result : executor.invokeAll(requests)) {
                if (result.get() == SessionStatus.ACTIVE) {
                    rotated++;
                }
            }
            assertEquals(1, rotated);
            assertEquals(SessionStatus.SESSION_COMPROMISED, sessions.check(account, session));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void unavailableRedisIsNotTreatedAsSuccessfulLogoutOrMissingSession() {
        var broken = RedisClient.create("redis://127.0.0.1:1?timeout=100ms");
        broken.setOptions(ClientOptions.builder().autoReconnect(false).build());
        try {
            var unavailable = new RedisSessionStoreAdapter(broken);
            assertThrows(SessionStorePort.UnavailableException.class,
                    () -> unavailable.logout(tokens.generate().hash()));
            assertThrows(SessionStorePort.UnavailableException.class,
                    () -> unavailable.check(UUID.randomUUID(), UUID.randomUUID()));
            assertThrows(SessionStorePort.UnavailableException.class,
                    () -> unavailable.find(tokens.generate().hash()));
            assertThrows(SessionStorePort.UnavailableException.class,
                    () -> unavailable.rotate(tokens.generate().hash(), tokens.generate().hash()));
        } finally {
            broken.shutdown();
        }
    }
}
