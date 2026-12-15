package com.kjh.auth.login.application.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kjh.auth.account.domain.LoginId;
import com.kjh.auth.login.application.exception.LoginException;
import com.kjh.auth.login.application.exception.SessionInactiveException;
import com.kjh.auth.login.application.port.in.dto.LoginCommand;
import com.kjh.auth.login.application.port.out.AccessTokenIssuer;
import com.kjh.auth.login.application.port.out.AccessTokenIssuer.IssuedAccessToken;
import com.kjh.auth.login.application.port.out.LoginCredentialCommit;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.application.service.LoginCredentialVerifier.VerifiedCredentials;
import com.kjh.auth.login.domain.SessionStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class LoginSessionTest {
    private static final UUID KEY = UUID.randomUUID();
    private final UUID account = UUID.randomUUID();
    private final Instant now = Instant.parse("2026-12-09T00:00:00Z");
    private final LoginCredentialVerifier verifier = mock(LoginCredentialVerifier.class);
    private final AccessTokenIssuer issuer = mock(AccessTokenIssuer.class);
    private final LoginCredentialCommit credentials = mock(LoginCredentialCommit.class);
    private final SessionStorePort sessions = mock(SessionStorePort.class);
    private final LoginCommand command = new LoginCommand(new LoginId("tester01"), "test-password");
    private final LoginService login = new LoginService(verifier, issuer,
            new LoginFinalization(credentials, sessions), new RefreshTokenGenerator(Clock.fixed(now, ZoneOffset.UTC)));

    private void verified() {
        when(verifier.verify(any(), anyString()))
                .thenReturn(Optional.of(new VerifiedCredentials(1, account, "hash", null)));
        when(issuer.issue(eq(account), any()))
                .thenReturn(new IssuedAccessToken("test-access", now.plus(Duration.ofHours(24))));
        when(credentials.commit(any())).thenReturn(true);
        when(credentials.createSessionIfCurrent(any(), any())).thenAnswer(invocation -> Optional.of(
                invocation.<java.util.function.BooleanSupplier>getArgument(1).getAsBoolean()));
    }

    @Test
    void responseAndRedisUseSameSessionAndActualAccessExpiration() {
        verified();
        when(sessions.create(eq(account), any(), anyString(), any())).thenReturn(true);
        var result = login.authenticate(command);
        verify(issuer).issue(account, result.sessionId());
        verify(sessions).create(account, result.sessionId(), RefreshTokenGenerator.hash(result.refreshToken()),
                now.plus(Duration.ofDays(7)));
        assertEquals(now.plus(Duration.ofHours(24)), result.accessTokenExpiresAt());
        assertEquals(now.plus(Duration.ofDays(7)), result.sessionExpiresAt());
        assertTrue(result.replacedPreviousSession());
        assertFalse(result.toString().contains(result.refreshToken()));
        assertFalse(result.toString().contains(result.accessToken()));
    }

    @Test
    void newLoginAlwaysCreatesNewSessionIdentifier() {
        verified();
        var first = login.authenticate(command);
        var second = login.authenticate(command);
        assertNotEquals(first.sessionId(), second.sessionId());
        assertNotEquals(first.refreshToken(), second.refreshToken());
    }

    @Test
    void invalidCredentialsAndSigningFailureNeverChangeSession() {
        when(verifier.verify(any(), anyString())).thenReturn(Optional.empty());
        assertThrows(LoginException.class, () -> login.authenticate(command));
        verifyNoInteractions(issuer, credentials, sessions);
        verified();
        when(issuer.issue(eq(account), any())).thenThrow(new AccessTokenIssuer.UnavailableException(new Exception()));
        var exception = assertThrows(LoginException.class, () -> login.authenticate(command));
        assertEquals(LoginException.Error.SERVICE_UNAVAILABLE, exception.error());
        verifyNoInteractions(credentials, sessions);
    }

    @Test
    void credentialChangeStopsSessionCreationAndRedisFailureReturnsUnavailable() {
        verified();
        when(credentials.commit(any())).thenReturn(false);
        var rejected = assertThrows(LoginException.class, () -> login.authenticate(command));
        assertEquals(LoginException.Error.INVALID_CREDENTIALS, rejected.error());
        verifyNoInteractions(sessions);
        when(credentials.commit(any())).thenReturn(true);
        when(sessions.create(eq(account), any(), anyString(), any()))
                .thenThrow(new SessionStorePort.UnavailableException());
        var unavailable = assertThrows(LoginException.class, () -> login.authenticate(command));
        assertEquals(LoginException.Error.SERVICE_UNAVAILABLE, unavailable.error());
    }

    @Test
    void logoutPassesOnlyHashAndDoesNotHideStorageFailure() {
        var service = sessionService();
        String token = "A".repeat(43);
        service.logout(token);
        verify(sessions).logout(RefreshTokenGenerator.hash(token));
        doThrow(new SessionStorePort.UnavailableException()).when(sessions).logout(anyString());
        assertThrows(SessionStorePort.UnavailableException.class, () -> service.logout(token));
    }

    private SessionService sessionService() {
        return new SessionService(sessions, issuer, new RefreshTokenGenerator(Clock.fixed(now, ZoneOffset.UTC)));
    }

    @Test
    void refreshRotatesTokenKeepsSessionAndDoesNotExtendExpiration() {
        UUID session = UUID.randomUUID();
        Instant sessionExpiresAt = now.plus(Duration.ofDays(3));
        String token = "A".repeat(43);
        when(sessions.find(RefreshTokenGenerator.hash(token)))
                .thenReturn(Optional.of(new SessionStorePort.StoredSession(account, session, sessionExpiresAt)));
        when(issuer.issue(account, session)).thenReturn(new IssuedAccessToken("test-access", now.plusSeconds(900)));
        when(sessions.rotate(eq(RefreshTokenGenerator.hash(token)), anyString(), anyString(), anyString()))
                .thenReturn(new SessionStorePort.RotateResult(SessionStatus.ACTIVE, null));
        var result = sessionService().refresh(token, KEY);
        var sealed = ArgumentCaptor.forClass(String.class);
        verify(sessions).rotate(eq(RefreshTokenGenerator.hash(token)),
                eq(RefreshTokenGenerator.hash(result.refreshToken())), eq(RefreshTokenGenerator.hash(KEY.toString())),
                sealed.capture());
        assertFalse(sealed.getValue().contains(result.refreshToken()));
        assertFalse(sealed.getValue().contains("test-access"));
        assertNotEquals(token, result.refreshToken());
        assertEquals(session, result.sessionId());
        assertEquals(sessionExpiresAt, result.sessionExpiresAt());
        assertEquals(now.plusSeconds(900), result.accessTokenExpiresAt());
        assertFalse(result.toString().contains(result.refreshToken()));
    }

    @Test
    void refreshRejectsUnknownAndInactiveTokensWithSessionReason() {
        String token = "B".repeat(43);
        when(sessions.find(anyString())).thenReturn(Optional.empty());
        var unknown = assertThrows(SessionInactiveException.class, () -> sessionService().refresh(token, KEY));
        assertEquals(SessionStatus.SESSION_INVALID, unknown.reason());
        verifyNoInteractions(issuer);
        when(sessions.find(anyString())).thenReturn(Optional.of(
                new SessionStorePort.StoredSession(account, UUID.randomUUID(), now.plusSeconds(60))));
        when(issuer.issue(eq(account), any())).thenReturn(new IssuedAccessToken("test-access", now.plusSeconds(60)));
        when(sessions.rotate(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(new SessionStorePort.RotateResult(SessionStatus.SESSION_COMPROMISED, null));
        var reused = assertThrows(SessionInactiveException.class, () -> sessionService().refresh(token, KEY));
        assertEquals(SessionStatus.SESSION_COMPROMISED, reused.reason());
    }

    @Test
    void refreshRetryReturnsStoredResultInsteadOfNewTokens() {
        UUID session = UUID.randomUUID();
        Instant sessionExpiresAt = now.plus(Duration.ofDays(3));
        String token = "D".repeat(43);
        when(sessions.find(anyString()))
                .thenReturn(Optional.of(new SessionStorePort.StoredSession(account, session, sessionExpiresAt)));
        when(issuer.issue(account, session)).thenReturn(new IssuedAccessToken("retry-access", now.plusSeconds(900)));
        var stored = new java.util.concurrent.atomic.AtomicReference<String>();
        // the store keeps the first call's sealed result and hands it back on retry
        when(sessions.rotate(anyString(), anyString(), anyString(), anyString())).thenAnswer(call -> {
            if (stored.get() == null) {
                stored.set(call.getArgument(3));
                return new SessionStorePort.RotateResult(SessionStatus.ACTIVE, null);
            }
            return new SessionStorePort.RotateResult(SessionStatus.ACTIVE, stored.get());
        });
        var first = sessionService().refresh(token, KEY);
        var retry = sessionService().refresh(token, KEY);
        assertEquals(first.accessToken(), retry.accessToken());
        assertEquals(first.refreshToken(), retry.refreshToken());
        assertEquals(first.accessTokenExpiresAt(), retry.accessTokenExpiresAt());
        assertEquals(sessionExpiresAt, retry.sessionExpiresAt());
        // a different old token cannot open the stored result
        var wrong = assertThrows(LoginException.class, () -> sessionService().refresh("E".repeat(43), KEY));
        assertEquals(LoginException.Error.SERVICE_UNAVAILABLE, wrong.error());
    }

    @Test
    void refreshSigningFailureLeavesTokenUnrotated() {
        String token = "C".repeat(43);
        when(sessions.find(anyString())).thenReturn(Optional.of(
                new SessionStorePort.StoredSession(account, UUID.randomUUID(), now.plusSeconds(60))));
        when(issuer.issue(eq(account), any())).thenThrow(new AccessTokenIssuer.UnavailableException(new Exception()));
        var exception = assertThrows(LoginException.class, () -> sessionService().refresh(token, KEY));
        assertEquals(LoginException.Error.SERVICE_UNAVAILABLE, exception.error());
        verify(sessions, never()).rotate(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void staleCredentialsNeverCreateOrReplaceSession() {
        verified();
        doReturn(Optional.empty()).when(credentials).createSessionIfCurrent(any(), any());
        var rejected = assertThrows(LoginException.class, () -> login.authenticate(command));
        assertEquals(LoginException.Error.INVALID_CREDENTIALS, rejected.error());
        verifyNoInteractions(sessions);
    }

    @Test
    void sessionGateUsesRehashedCredentialAndCleansUpOnDatabaseCommitFailure() {
        verified();
        when(verifier.verify(any(), anyString()))
                .thenReturn(Optional.of(new VerifiedCredentials(1, account, "old-hash", "new-hash")));
        doAnswer(invocation -> {
            invocation.<java.util.function.BooleanSupplier>getArgument(1).getAsBoolean();
            throw new LoginCredentialCommit.UnavailableException(new Exception());
        }).when(credentials).createSessionIfCurrent(any(), any());
        var error = assertThrows(LoginException.class, () -> login.authenticate(command));
        assertEquals(LoginException.Error.SERVICE_UNAVAILABLE, error.error());
        verify(credentials).createSessionIfCurrent(
                eq(new LoginCredentialCommit.CommitRequest(1, account, "new-hash", null)), any());
        verify(sessions).logout(anyString());
    }

    @Test
    void cleanupFailureDoesNotHideOriginalFinalizationFailure() {
        verified();
        var original = new LoginCredentialCommit.UnavailableException(new Exception());
        var cleanup = new SessionStorePort.UnavailableException();
        doThrow(original).when(credentials).createSessionIfCurrent(any(), any());
        doThrow(cleanup).when(sessions).logout(anyString());
        var error = assertThrows(LoginException.class, () -> login.authenticate(command));
        assertEquals(LoginException.Error.SERVICE_UNAVAILABLE, error.error());
        assertSame(original, error.getCause().getCause());
        assertArrayEquals(new Throwable[]{cleanup}, original.getSuppressed());
    }
}
