package com.kjh.auth.withdrawal.application.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.kjh.auth.login.application.port.out.LoginPasswordVerifier;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.domain.SessionStatus;
import com.kjh.auth.withdrawal.application.exception.WithdrawalException;
import com.kjh.auth.withdrawal.application.exception.WithdrawalException.Error;
import com.kjh.auth.login.application.port.out.AccessTokenVerifier;
import com.kjh.auth.withdrawal.application.port.out.WithdrawalStorePort;
import com.kjh.auth.withdrawal.application.port.out.WithdrawalStorePort.StoredCredentials;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WithdrawalServiceTest {
    private final UUID account = UUID.randomUUID();
    private final UUID session = UUID.randomUUID();
    private final AccessTokenVerifier identities = mock(AccessTokenVerifier.class);
    private final WithdrawalStorePort store = mock(WithdrawalStorePort.class);
    private final SessionStorePort sessions = mock(SessionStorePort.class);
    private final LoginPasswordVerifier passwords = mock(LoginPasswordVerifier.class);
    private final Instant now = Instant.parse("2026-12-11T00:00:00Z");
    private final WithdrawalService service = new WithdrawalService(identities, store, sessions, passwords,
            Clock.fixed(now, ZoneOffset.UTC));
    private String hash = "stored-hash";
    private boolean socialOnly;

    @BeforeEach
    void setup() {
        when(identities.verify("token")).thenReturn(
                new AccessTokenVerifier.Identity(account, session, now, now.plusSeconds(3600)));
        when(sessions.check(account, session)).thenReturn(SessionStatus.ACTIVE);
        doAnswer(call -> {
            Consumer<StoredCredentials> authorize = call.getArgument(1);
            authorize.accept(new StoredCredentials(hash, socialOnly));
            return null;
        }).when(store).withdraw(eq(account), any());
    }

    @Test
    void verifiesNormalizedPasswordBeforeRevokingSessions() {
        when(passwords.matches("가-password", hash)).thenReturn(true);
        service.withdraw("token", "가-password");
        var ordered = inOrder(sessions, passwords);
        ordered.verify(sessions).check(account, session);
        ordered.verify(passwords).matches("가-password", hash);
        ordered.verify(sessions).revokeAll(account);
    }

    @Test
    void invalidAccessTokenRequiresAuthenticationWithoutTouchingStore() {
        when(identities.verify("bad")).thenThrow(new AccessTokenVerifier.InvalidAccessTokenException());
        assertError(Error.AUTHENTICATION_REQUIRED, () -> service.withdraw("bad", "password"));
        verifyNoInteractions(store);
    }

    @Test
    void wrongPasswordDoesNotRevokeSessions() {
        assertError(Error.INVALID_PASSWORD, () -> service.withdraw("token", "wrong"));
        verify(sessions, never()).revokeAll(any());
    }

    @Test
    void socialAccountWithdrawsWithoutPasswordWithinTenMinutesOfLogin() {
        hash = null;
        socialOnly = true;
        when(identities.verify("token")).thenReturn(
                new AccessTokenVerifier.Identity(account, session, now.minus(Duration.ofMinutes(10)),
                        now.plusSeconds(3600)));
        service.withdraw("token", null);
        verifyNoInteractions(passwords);
        verify(sessions).revokeAll(account);
    }

    @Test
    void socialAccountRequiresReloginAfterTenMinutes() {
        hash = null;
        socialOnly = true;
        when(identities.verify("token")).thenReturn(
                new AccessTokenVerifier.Identity(account, session, now.minus(Duration.ofMinutes(10)).minusSeconds(1),
                        now.plusSeconds(3600)));
        assertError(Error.REAUTHENTICATION_REQUIRED, () -> service.withdraw("token", null));
        verifyNoInteractions(passwords);
        verify(sessions, never()).revokeAll(any());
    }

    @Test
    void missingOrEmptyCredentialWithoutSocialLinkIsNotPasswordless() {
        for (String stored : new String[]{null, ""}) {
            hash = stored;
            assertError(Error.INVALID_PASSWORD, () -> service.withdraw("token", null));
        }
        verify(sessions, never()).revokeAll(any());
    }

    @Test
    void credentialRowWithNullHashIsRejectedAndKeepsSession() {
        // Adapter reports socialOnly=false when a credential row exists, even if its hash is NULL and a link exists.
        hash = null;
        socialOnly = false;
        assertError(Error.INVALID_PASSWORD, () -> service.withdraw("token", null));
        verify(sessions, never()).revokeAll(any());
        verifyNoInteractions(passwords);
    }

    @Test
    void passwordAccountStillRequiresPassword() {
        assertError(Error.INVALID_PASSWORD, () -> service.withdraw("token", null));
        verifyNoInteractions(passwords);
        verify(sessions, never()).revokeAll(any());
    }

    @Test
    void expiredOrRevokedSessionCannotWithdraw() {
        when(sessions.check(account, session)).thenReturn(SessionStatus.SESSION_LOGGED_OUT);
        assertError(Error.AUTHENTICATION_REQUIRED, () -> service.withdraw("token", "password"));
        verifyNoInteractions(passwords);
    }

    @Test
    void redisFailureIsReportedAndNotHidden() {
        when(passwords.matches(anyString(), eq(hash))).thenReturn(true);
        doThrow(new SessionStorePort.UnavailableException()).when(sessions).revokeAll(account);
        assertError(Error.SERVICE_UNAVAILABLE, () -> service.withdraw("token", "password"));
    }

    @Test
    void oversizedPasswordDoesNotEnterTransaction() {
        assertError(Error.INVALID_PASSWORD, () -> service.withdraw("token", "a".repeat(513)));
        verifyNoInteractions(store);
    }

    private static void assertError(Error expected, Runnable operation) {
        assertEquals(expected, assertThrows(WithdrawalException.class, operation::run).error());
    }
}
