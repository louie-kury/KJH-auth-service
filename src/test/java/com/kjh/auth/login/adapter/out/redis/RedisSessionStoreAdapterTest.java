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
    private static final String OP = RefreshTokenGenerator.hash("operation");
    private final RefreshTokenGenerator tokens = new RefreshTokenGenerator(Clock.systemUTC());

    /** Rotates as a fresh operation, so a used token is never mistaken for a retry. */
    private static SessionStatus rotate(String tokenHash, String newTokenHash) {
        return sessions.rotate(tokenHash, newTokenHash, RefreshTokenGenerator.hash(UUID.randomUUID().toString()),
                "sealed").status();
    }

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
    void demoConcurrentLoginsKeepAllSessionsActiveAndOtherAccountsSingle() throws Exception {
        UUID account = UUID.randomUUID();
        var demo = new RedisSessionStoreAdapter(redis, account, Instant.now().plusSeconds(3600));
        List<UUID> ids = new ArrayList<>();
        List<Callable<Boolean>> requests = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            UUID id = UUID.randomUUID();
            var token = tokens.generate();
            ids.add(id);
            requests.add(() -> demo.create(account, id, token.hash(), token.expiresAt()));
        }
        var executor = Executors.newFixedThreadPool(8);
        try {
            for (var result : executor.invokeAll(requests)) {
                assertFalse(result.get());
            }
            for (UUID id : ids) {
                assertEquals(SessionStatus.ACTIVE, sessions.check(account, id));
            }
        } finally {
            executor.shutdownNow();
        }
        UUID other = UUID.randomUUID();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        var token = tokens.generate();
        demo.create(other, first, token.hash(), token.expiresAt());
        var next = tokens.generate();
        assertTrue(demo.create(other, second, next.hash(), next.expiresAt()));
        assertEquals(SessionStatus.SESSION_REPLACED, demo.check(other, first));
        assertEquals(SessionStatus.ACTIVE, demo.check(other, second));
    }

    @Test
    void demoLogoutAndCompromiseAffectOnlyTheirOwnSession() {
        UUID account = UUID.randomUUID();
        var demo = new RedisSessionStoreAdapter(redis, account, Instant.now().plusSeconds(3600));
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        var firstToken = tokens.generate();
        var secondToken = tokens.generate();
        demo.create(account, first, firstToken.hash(), firstToken.expiresAt());
        demo.create(account, second, secondToken.hash(), secondToken.expiresAt());
        demo.logout(firstToken.hash());
        assertEquals(SessionStatus.SESSION_LOGGED_OUT, demo.check(account, first));
        assertEquals(SessionStatus.ACTIVE, demo.check(account, second));
        UUID third = UUID.randomUUID();
        var thirdToken = tokens.generate();
        demo.create(account, third, thirdToken.hash(), thirdToken.expiresAt());
        var rotated = tokens.generate();
        assertEquals(SessionStatus.ACTIVE, demo.rotate(secondToken.hash(), rotated.hash(), OP, "sealed").status());
        assertEquals(SessionStatus.SESSION_COMPROMISED, demo.rotate(secondToken.hash(), tokens.generate().hash(),
                RefreshTokenGenerator.hash("different-operation"), "sealed").status());
        assertEquals(SessionStatus.SESSION_COMPROMISED, demo.check(account, second));
        assertEquals(SessionStatus.ACTIVE, demo.check(account, third));
    }

    @Test
    void demoRevocationEndsAllSessionsAndNewLoginCannotReviveThem() {
        UUID account = UUID.randomUUID();
        var demo = new RedisSessionStoreAdapter(redis, account, Instant.now().plusSeconds(3600));
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        var firstToken = tokens.generate();
        var secondToken = tokens.generate();
        demo.create(account, first, firstToken.hash(), firstToken.expiresAt());
        demo.create(account, second, secondToken.hash(), secondToken.expiresAt());
        demo.revokeAll(account);
        assertEquals(SessionStatus.SESSION_LOGGED_OUT, demo.check(account, first));
        assertEquals(SessionStatus.SESSION_LOGGED_OUT, demo.check(account, second));
        UUID fresh = UUID.randomUUID();
        var freshToken = tokens.generate();
        demo.create(account, fresh, freshToken.hash(), freshToken.expiresAt());
        assertEquals(SessionStatus.SESSION_LOGGED_OUT, demo.check(account, first));
        assertEquals(SessionStatus.SESSION_LOGGED_OUT, demo.check(account, second));
        assertEquals(SessionStatus.SESSION_LOGGED_OUT,
                demo.rotate(firstToken.hash(), tokens.generate().hash(), OP, "sealed").status());
        assertEquals(SessionStatus.ACTIVE, demo.check(account, fresh));
        demo.logout(firstToken.hash());
        assertEquals(SessionStatus.ACTIVE, demo.check(account, fresh));
    }

    @Test
    void demoDeadlineRejectsChecksRotationAndCachedReplayAtExactBoundary() {
        UUID account = UUID.randomUUID();
        Instant deadline = Instant.now().plusSeconds(3600);
        var demo = new RedisSessionStoreAdapter(redis, account, deadline);
        UUID id = UUID.randomUUID();
        var token = tokens.generate();
        var next = tokens.generate();
        demo.create(account, id, token.hash(), token.expiresAt());
        assertEquals(SessionStatus.ACTIVE, demo.rotate(token.hash(), next.hash(), OP, "sealed").status());
        try (var connection = redis.connect()) {
            var commands = connection.sync();
            assertEquals(deadline.toEpochMilli(), commands.pexpiretime("auth:session:account:" + account));
            assertEquals(token.expiresAt().toEpochMilli(), commands.pexpiretime("auth:session:state:" + id));
            // Set the stored deadline to Redis's current millisecond without a timing-dependent sleep.
            commands.eval("""
                    local t = redis.call('TIME')
                    redis.call('HSET', KEYS[1], 'concurrentUntil',
                        tostring(tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)))
                    return 1
                    """, io.lettuce.core.ScriptOutputType.INTEGER,
                    new String[]{"auth:session:state:" + id});
        }
        assertEquals(SessionStatus.SESSION_EXPIRED, demo.check(account, id));
        assertEquals(SessionStatus.SESSION_EXPIRED, demo.rotate(next.hash(), tokens.generate().hash(), OP, "x").status());
        assertEquals(SessionStatus.SESSION_EXPIRED, demo.rotate(token.hash(), next.hash(), OP, "sealed").status());
    }

    @Test
    void demoActivationReplacesAnExistingOrdinarySessionOnce() {
        UUID account = UUID.randomUUID();
        UUID previous = UUID.randomUUID();
        var oldToken = tokens.generate();
        sessions.create(account, previous, oldToken.hash(), oldToken.expiresAt());
        var demo = new RedisSessionStoreAdapter(redis, account, Instant.now().plusSeconds(3600));
        UUID current = UUID.randomUUID();
        var token = tokens.generate();
        assertTrue(demo.create(account, current, token.hash(), token.expiresAt()));
        assertEquals(SessionStatus.SESSION_REPLACED, sessions.check(account, previous));
        assertEquals(SessionStatus.ACTIVE, sessions.check(account, current));
        sessions.logout(oldToken.hash());
        assertEquals(SessionStatus.ACTIVE, sessions.check(account, current));
    }

    @Test
    void expiredDemoConfigurationRestoresSingleSessionCreation() {
        UUID account = UUID.randomUUID();
        var demo = new RedisSessionStoreAdapter(redis, account, Instant.EPOCH);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        var token = tokens.generate();
        var next = tokens.generate();
        demo.create(account, first, token.hash(), token.expiresAt());
        assertTrue(demo.create(account, second, next.hash(), next.expiresAt()));
        assertEquals(SessionStatus.SESSION_REPLACED, demo.check(account, first));
        assertEquals(SessionStatus.ACTIVE, demo.check(account, second));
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
        assertEquals(SessionStatus.ACTIVE, rotate(first.hash(), second.hash()));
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
        rotate(first.hash(), second.hash());
        assertEquals(SessionStatus.SESSION_COMPROMISED, rotate(first.hash(), tokens.generate().hash()));
        assertEquals(SessionStatus.SESSION_COMPROMISED, sessions.check(account, session));
        assertEquals(SessionStatus.SESSION_COMPROMISED, rotate(second.hash(), tokens.generate().hash()));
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
        assertEquals(SessionStatus.SESSION_LOGGED_OUT, rotate(token.hash(), tokens.generate().hash()));
        assertEquals(SessionStatus.SESSION_LOGGED_OUT, sessions.check(account, session));
        String unknown = tokens.generate().hash();
        assertTrue(sessions.find(unknown).isEmpty());
        assertEquals(SessionStatus.SESSION_INVALID, rotate(unknown, tokens.generate().hash()));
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
        assertEquals(SessionStatus.ACTIVE, rotate(token.hash(), tokens.generate().hash()));
        assertEquals(SessionStatus.SESSION_COMPROMISED, rotate(token.hash(), tokens.generate().hash()));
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
            requests.add(() -> rotate(token.hash(), next));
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
    void sameOperationRetryReturnsStoredResultWithoutRotatingAgain() {
        UUID account = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        var first = tokens.generate();
        var second = tokens.generate();
        sessions.create(account, session, first.hash(), first.expiresAt());
        var rotated = sessions.rotate(first.hash(), second.hash(), OP, "sealed-1");
        assertEquals(new SessionStorePort.RotateResult(SessionStatus.ACTIVE, null), rotated);
        var retry = sessions.rotate(first.hash(), tokens.generate().hash(), OP, "sealed-2");
        assertEquals(new SessionStorePort.RotateResult(SessionStatus.ACTIVE, "sealed-1"), retry);
        try (var connection = redis.connect()) {
            var commands = connection.sync();
            assertEquals(second.hash(), commands.hget("auth:session:state:" + session, "refreshHash"));
            long ttl = commands.pttl("auth:session:replay:" + first.hash());
            assertTrue(ttl > 0 && ttl <= 60_000, "ttl=" + ttl);
        }
        assertEquals(SessionStatus.ACTIVE, sessions.check(account, session));
    }

    @Test
    void retryWithOtherOperationOrAfterWindowOrOnOtherTokenIsReuse() {
        UUID session = UUID.randomUUID();
        var first = tokens.generate();
        var second = tokens.generate();
        sessions.create(UUID.randomUUID(), session, first.hash(), first.expiresAt());
        sessions.rotate(first.hash(), second.hash(), OP, "sealed");
        // the same key on another token must not count as the same operation
        var other = tokens.generate();
        UUID otherSession = UUID.randomUUID();
        sessions.create(UUID.randomUUID(), otherSession, other.hash(), other.expiresAt());
        assertEquals(SessionStatus.ACTIVE, sessions.rotate(other.hash(), tokens.generate().hash(), OP, "x").status());
        assertEquals(SessionStatus.SESSION_COMPROMISED,
                sessions.rotate(first.hash(), tokens.generate().hash(), RefreshTokenGenerator.hash("another"), "y")
                        .status());
        assertNull(sessions.rotate(first.hash(), tokens.generate().hash(), OP, "z").replay());
        // window elapsed: record gone
        var third = tokens.generate();
        var fourth = tokens.generate();
        sessions.create(UUID.randomUUID(), UUID.randomUUID(), third.hash(), third.expiresAt());
        sessions.rotate(third.hash(), fourth.hash(), OP, "sealed");
        try (var connection = redis.connect()) {
            connection.sync().del("auth:session:replay:" + third.hash());
        }
        assertEquals(SessionStatus.SESSION_COMPROMISED,
                sessions.rotate(third.hash(), tokens.generate().hash(), OP, "w").status());
    }

    @Test
    void replayIsRefusedAfterLogoutNextRotationOrExpiryCap() {
        UUID session = UUID.randomUUID();
        var first = tokens.generate();
        var second = tokens.generate();
        sessions.create(UUID.randomUUID(), session, first.hash(), first.expiresAt());
        sessions.rotate(first.hash(), second.hash(), OP, "sealed");
        // a later rotation drops the already-used result
        assertEquals(SessionStatus.ACTIVE, rotate(second.hash(), tokens.generate().hash()));
        try (var connection = redis.connect()) {
            assertEquals(0, connection.sync().exists("auth:session:replay:" + first.hash()));
        }
        var third = tokens.generate();
        var fourth = tokens.generate();
        sessions.create(UUID.randomUUID(), UUID.randomUUID(), third.hash(), third.expiresAt());
        sessions.rotate(third.hash(), fourth.hash(), OP, "sealed");
        sessions.logout(fourth.hash());
        var result = sessions.rotate(third.hash(), tokens.generate().hash(), OP, "x");
        assertEquals(new SessionStorePort.RotateResult(SessionStatus.SESSION_LOGGED_OUT, null), result);
    }

    @Test
    void replayExpiresWithSessionWhenSessionEndsSoonerThanWindow() {
        UUID session = UUID.randomUUID();
        var first = tokens.generate();
        var second = tokens.generate();
        sessions.create(UUID.randomUUID(), session, first.hash(), Instant.now().plusSeconds(20));
        sessions.rotate(first.hash(), second.hash(), OP, "sealed");
        try (var connection = redis.connect()) {
            long ttl = connection.sync().pttl("auth:session:replay:" + first.hash());
            assertTrue(ttl > 0 && ttl <= 20_000, "ttl=" + ttl);
        }
    }

    @Test
    void concurrentRetriesOfOneOperationRotateOnceAndShareResult() throws Exception {
        var token = tokens.generate();
        sessions.create(UUID.randomUUID(), UUID.randomUUID(), token.hash(), token.expiresAt());
        List<Callable<SessionStorePort.RotateResult>> requests = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            String next = tokens.generate().hash();
            String sealed = "sealed-" + i;
            requests.add(() -> sessions.rotate(token.hash(), next, OP, sealed));
        }
        var executor = Executors.newFixedThreadPool(8);
        try {
            var results = executor.invokeAll(requests).stream().map(f -> {
                try {
                    return f.get();
                } catch (Exception exception) {
                    throw new AssertionError(exception);
                }
            }).toList();
            var winners = results.stream().filter(r -> r.replay() == null).toList();
            assertEquals(1, winners.size());
            assertTrue(results.stream().allMatch(r -> r.status() == SessionStatus.ACTIVE));
            long replayed = results.stream().filter(r -> r.replay() != null).count();
            assertEquals(7, replayed);
            assertEquals(1, results.stream().map(r -> r.replay()).filter(s -> s != null).distinct().count());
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
                    () -> unavailable.rotate(tokens.generate().hash(), tokens.generate().hash(), OP, "x"));
        } finally {
            broken.shutdown();
        }
    }
}
