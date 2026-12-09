package com.kjh.auth.login.application.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kjh.auth.account.domain.LoginId;
import com.kjh.auth.login.application.exception.LoginException;
import com.kjh.auth.login.application.port.in.dto.LoginCommand;
import com.kjh.auth.login.application.port.out.AccessTokenIssuer;
import com.kjh.auth.login.application.port.out.AccessTokenIssuer.IssuedAccessToken;
import com.kjh.auth.login.application.port.out.LoginCredentialCommit;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.application.service.LoginCredentialVerifier.VerifiedCredentials;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LoginSessionTest {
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
        var service = new SessionService(sessions);
        String token = "A".repeat(43);
        service.logout(token);
        verify(sessions).logout(RefreshTokenGenerator.hash(token));
        doThrow(new SessionStorePort.UnavailableException()).when(sessions).logout(anyString());
        assertThrows(SessionStorePort.UnavailableException.class, () -> service.logout(token));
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
