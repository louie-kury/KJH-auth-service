package com.kjh.auth.login.application.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kjh.auth.login.application.port.out.AccessTokenVerifier;
import com.kjh.auth.login.application.port.out.BffSessionStorePort;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.domain.BffSession;
import com.kjh.auth.login.domain.SessionStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class BffSessionServiceTest {
    private final Instant now = Instant.parse("2026-12-14T00:00:00Z");
    private final UUID accountId = UUID.randomUUID();
    private final UUID authSessionId = UUID.randomUUID();
    private final BffSession.User user = new BffSession.User(accountId, "test@example.test", "회원", "");
    private final AccessTokenVerifier tokens = mock(AccessTokenVerifier.class);
    private final SessionStorePort authSessions = mock(SessionStorePort.class);
    private final BffSessionStorePort storage = mock(BffSessionStorePort.class);
    private final BffSessionService service = new BffSessionService(
            tokens, authSessions, storage, Clock.fixed(now, ZoneOffset.UTC));

    @BeforeEach
    void setup() {
        when(tokens.verify("access")).thenReturn(new AccessTokenVerifier.Identity(
                accountId, authSessionId, now, now.plusSeconds(600)));
        when(authSessions.check(accountId, authSessionId)).thenReturn(SessionStatus.ACTIVE);
        when(storage.create(anyString(), any())).thenReturn(true);
    }

    @Test
    void createsRandomIdAndStoresOnlyItsHashWithJwtExpiration() {
        var created = service.create("access", "refresh", user);
        var second = service.create("access", "refresh", user);
        assertTrue(created.sessionId().matches("[A-Za-z0-9_-]{43}"));
        assertNotEquals(created.sessionId(), second.sessionId());
        assertEquals(now.plusSeconds(600).getEpochSecond(), created.expiresAt());
        var saved = ArgumentCaptor.forClass(BffSession.class);
        verify(storage).create(eq(RefreshTokenGenerator.hash(created.sessionId())), saved.capture());
        assertEquals(created.expiresAt(), saved.getValue().expiresAt());
        assertEquals(user, saved.getValue().user());
        assertFalse(saved.getValue().toString().contains("access"));
        assertFalse(created.toString().contains(created.sessionId()));
    }

    @Test
    void rejectsInvalidTokensMismatchedUsersInactiveAndExpiredSessionsBeforeWriting() {
        when(tokens.verify("bad")).thenThrow(new AccessTokenVerifier.InvalidAccessTokenException());
        assertThrows(AccessTokenVerifier.InvalidAccessTokenException.class,
                () -> service.create("bad", "refresh", user));
        assertThrows(AccessTokenVerifier.InvalidAccessTokenException.class, () -> service.create("access", "refresh",
                new BffSession.User(UUID.randomUUID(), "other@example.test", "다른 회원", "")));
        for (var status : SessionStatus.values()) {
            if (status != SessionStatus.ACTIVE) {
                when(authSessions.check(accountId, authSessionId)).thenReturn(status);
                assertThrows(AccessTokenVerifier.InvalidAccessTokenException.class,
                        () -> service.create("access", "refresh", user));
            }
        }
        when(authSessions.check(accountId, authSessionId)).thenReturn(SessionStatus.ACTIVE);
        when(tokens.verify("access")).thenReturn(new AccessTokenVerifier.Identity(accountId, authSessionId, now, now));
        assertThrows(AccessTokenVerifier.InvalidAccessTokenException.class,
                () -> service.create("access", "refresh", user));
        verify(storage, never()).create(anyString(), any());
    }

    @Test
    void distinguishesMissingInvalidAndReplacedSessionsFromStorageFailure() {
        String hash = RefreshTokenGenerator.hash("id");
        var session = new BffSession("access", "refresh", now.plusSeconds(600).getEpochSecond(), user);
        when(storage.read(hash)).thenReturn(Optional.empty());
        assertTrue(service.read("id").isEmpty());
        when(storage.read(hash)).thenReturn(Optional.of(session));
        assertEquals(session, service.read("id").orElseThrow());
        when(authSessions.check(accountId, authSessionId)).thenReturn(SessionStatus.SESSION_REPLACED);
        assertTrue(service.read("id").isEmpty());
        when(authSessions.check(accountId, authSessionId)).thenThrow(new SessionStorePort.UnavailableException());
        assertThrows(SessionStorePort.UnavailableException.class, () -> service.read("id"));
        when(storage.read(hash)).thenThrow(new BffSessionStorePort.UnavailableException());
        assertThrows(BffSessionStorePort.UnavailableException.class, () -> service.read("id"));
        verify(storage, never()).delete(anyString());
        verify(storage, never()).create(anyString(), any());
    }

    @Test
    void rejectsStoredExpirationChangesAndInvalidJwtWithoutExtendingLifetime() {
        String hash = RefreshTokenGenerator.hash("id");
        when(storage.read(hash)).thenReturn(Optional.of(
                new BffSession("access", "refresh", now.plusSeconds(601).getEpochSecond(), user)));
        assertTrue(service.read("id").isEmpty());
        when(tokens.verify("access")).thenThrow(new AccessTokenVerifier.InvalidAccessTokenException());
        assertTrue(service.read("id").isEmpty());
        verify(storage, never()).create(anyString(), any());
    }

    @Test
    void failsCreationWhenStorageDoesNotConfirmAndDeletesOnlyTheBffKey() {
        when(storage.create(anyString(), any())).thenReturn(false);
        assertThrows(BffSessionStorePort.UnavailableException.class,
                () -> service.create("access", "refresh", user));
        service.delete("id");
        service.delete("id");
        verify(storage, times(2)).delete(RefreshTokenGenerator.hash("id"));
        verify(authSessions, never()).logout(anyString());
        verify(authSessions, never()).revokeAll(any());
    }
}
