package com.kjh.auth.account.application.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.kjh.auth.account.application.exception.MyAccountException;
import com.kjh.auth.account.application.exception.MyAccountException.Error;
import com.kjh.auth.account.application.port.in.dto.MyAccountResult;
import com.kjh.auth.account.application.port.in.dto.UpdateMyAccountCommand;
import com.kjh.auth.account.application.port.out.MyAccountStorePort;
import com.kjh.auth.login.application.port.out.AccessTokenVerifier;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.domain.SessionStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class MyAccountServiceTest {
    private final UUID account = UUID.randomUUID();
    private final UUID session = UUID.randomUUID();
    private final AccessTokenVerifier tokens = mock(AccessTokenVerifier.class);
    private final SessionStorePort sessions = mock(SessionStorePort.class);
    private final MyAccountStorePort accounts = mock(MyAccountStorePort.class);
    private final MyAccountService service = new MyAccountService(tokens, sessions, accounts);
    private final MyAccountResult result = new MyAccountResult(account, "caregiver01", "홍길동", "01012345678",
            "caregiver@example.com", "서울특별시 중구", "FEMALE", LocalDate.of(1980, 5, 17));

    @BeforeEach
    void setup() {
        when(tokens.verify("token")).thenReturn(new AccessTokenVerifier.Identity(
                account, session, Instant.now(), Instant.now().plusSeconds(600)));
        when(sessions.check(account, session)).thenReturn(SessionStatus.ACTIVE);
        when(accounts.findActive(account)).thenReturn(Optional.of(result));
    }

    @Test
    void returnsOnlyTokenSubjectsAccount() {
        assertSame(result, service.find("token"));
        verify(accounts).findActive(account);
        assertFalse(result.toString().contains("홍길동"));
    }

    @Test
    void updatesOnlyVerifiedTokenSubject() {
        var command = new UpdateMyAccountCommand("김길동", null, null);
        when(accounts.updateActive(account, command)).thenReturn(result);
        assertSame(result, service.update("token", command));
        verify(accounts).updateActive(account, command);
        verify(accounts, never()).findActive(any());
    }

    @Test
    void invalidTokenCannotUpdate() {
        when(tokens.verify("bad")).thenThrow(new AccessTokenVerifier.InvalidAccessTokenException());
        assertError(Error.AUTHENTICATION_REQUIRED,
                () -> service.update("bad", new UpdateMyAccountCommand("김길동", null, null)));
        verifyNoInteractions(sessions, accounts);
    }

    @ParameterizedTest
    @EnumSource(value = SessionStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void inactiveSessionCannotUpdate(SessionStatus status) {
        when(sessions.check(account, session)).thenReturn(status);
        assertError(Error.AUTHENTICATION_REQUIRED,
                () -> service.update("token", new UpdateMyAccountCommand("김길동", null, null)));
        verifyNoInteractions(accounts);
    }

    @Test
    void sessionStoreFailurePreventsUpdate() {
        when(sessions.check(account, session)).thenThrow(new SessionStorePort.UnavailableException());
        assertError(Error.SERVICE_UNAVAILABLE,
                () -> service.update("token", new UpdateMyAccountCommand("김길동", null, null)));
        verifyNoInteractions(accounts);
    }

    @ParameterizedTest
    @EnumSource(Error.class)
    void updateStoreFailureIsPreserved(Error error) {
        var command = new UpdateMyAccountCommand(null, null, "부산광역시 중구");
        when(accounts.updateActive(account, command)).thenThrow(new MyAccountException(error));
        assertError(error, () -> service.update("token", command));
    }

    @Test
    void invalidTokenRequiresAuthenticationWithoutLookup() {
        when(tokens.verify("bad")).thenThrow(new AccessTokenVerifier.InvalidAccessTokenException());
        assertError(Error.AUTHENTICATION_REQUIRED, () -> service.find("bad"));
        verifyNoInteractions(sessions, accounts);
    }

    @ParameterizedTest
    @EnumSource(value = SessionStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
    void inactiveSessionRequiresAuthenticationWithoutLookup(SessionStatus status) {
        when(sessions.check(account, session)).thenReturn(status);
        assertError(Error.AUTHENTICATION_REQUIRED, () -> service.find("token"));
        verifyNoInteractions(accounts);
    }

    @Test
    void suspendedOrWithdrawnAccountRequiresAuthentication() {
        when(accounts.findActive(account)).thenReturn(Optional.empty());
        assertError(Error.AUTHENTICATION_REQUIRED, () -> service.find("token"));
    }

    @Test
    void sessionStoreFailureIsServiceUnavailable() {
        when(sessions.check(account, session)).thenThrow(new SessionStorePort.UnavailableException());
        assertError(Error.SERVICE_UNAVAILABLE, () -> service.find("token"));
        verifyNoInteractions(accounts);
    }

    private static void assertError(Error expected, Runnable operation) {
        assertEquals(expected, assertThrows(MyAccountException.class, operation::run).error());
    }
}
