package com.kjh.auth.login.application.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kjh.auth.login.application.exception.LoginException;
import com.kjh.auth.login.application.exception.LoginException.Error;
import com.kjh.auth.login.application.port.in.dto.SocialLoginCommand;
import com.kjh.auth.login.application.port.out.AccessTokenIssuer;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.application.port.out.SocialAccountStore;
import com.kjh.auth.login.application.port.out.SocialAccountStore.LinkedAccount;
import com.kjh.auth.login.application.port.out.SocialIdentityPort;
import com.kjh.auth.login.application.port.out.SocialIdentityPort.SocialIdentity;
import com.kjh.auth.login.domain.SocialProvider;
import com.kjh.auth.signup.application.exception.CaregiverSignupException;
import com.kjh.auth.signup.application.service.MemberProfileSetupService;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SocialLoginServiceTest {
    private final SocialIdentityPort identities = mock(SocialIdentityPort.class);
    private final SocialAccountStore accounts = mock(SocialAccountStore.class);
    private final MemberProfileSetupService profiles = mock(MemberProfileSetupService.class);
    private final AccessTokenIssuer accessTokens = mock(AccessTokenIssuer.class);
    private final SessionStorePort sessions = mock(SessionStorePort.class);
    private final SocialLoginService service = new SocialLoginService(identities, accounts, profiles, accessTokens,
            sessions, new RefreshTokenGenerator(Clock.systemUTC()));
    private final SocialIdentity identity = new SocialIdentity(SocialProvider.KAKAO, "42", "a@example.com");
    private final UUID uuid = UUID.randomUUID();

    @BeforeEach
    void setup() {
        when(identities.verify(SocialProvider.KAKAO, "token")).thenReturn(Optional.of(identity));
        when(accessTokens.issue(eq(uuid), any())).thenReturn(
                new AccessTokenIssuer.IssuedAccessToken("jwt", Instant.now().plusSeconds(60)));
        when(accounts.createSessionIfLinked(any(), eq(identity), any())).thenAnswer(call -> {
            BooleanSupplier create = call.getArgument(2);
            return Optional.of(create.getAsBoolean());
        });
    }

    @Test
    void linkedAccountLogsInWithoutProfileSetup() {
        when(accounts.resolve(eq(identity), any(), any(), any())).thenReturn(new LinkedAccount(1, uuid, false));
        var result = service.authenticate(command("42"));
        assertEquals("jwt", result.accessToken());
        verify(sessions).create(eq(uuid), eq(result.sessionId()), anyString(), any());
        verifyNoInteractions(profiles);
    }

    @Test
    void newAccountStartsProfileSetupAndStillLogsInWhenMemberIsDown() {
        when(accounts.resolve(eq(identity), any(), eq("홍길동"), any())).thenReturn(new LinkedAccount(1, uuid, true));
        when(profiles.retry(uuid.toString())).thenThrow(
                new CaregiverSignupException(CaregiverSignupException.Error.SERVICE_UNAVAILABLE));
        assertEquals("jwt", service.authenticate(command(null)).accessToken());
        verify(profiles).retry(uuid.toString());
    }

    @Test
    void missingVerifiedEmailRejectsOnlyNewSignup() {
        when(identities.verify(SocialProvider.KAKAO, "token"))
                .thenReturn(Optional.of(new SocialIdentity(SocialProvider.KAKAO, "42", null)));
        when(accounts.resolve(any(), isNull(), any(), any())).thenThrow(new SocialAccountStore.EmailRequiredException());
        assertError(Error.SOCIAL_EMAIL_REQUIRED, () -> service.authenticate(command("42")));
        verify(sessions, never()).create(any(), any(), any(), any());
    }

    @Test
    void invalidTokenOrMismatchedAccountIdIsRejected() {
        assertError(Error.SOCIAL_AUTHENTICATION_FAILED, () -> service.authenticate(command("other")));
        when(identities.verify(SocialProvider.KAKAO, "token")).thenReturn(Optional.empty());
        assertError(Error.SOCIAL_AUTHENTICATION_FAILED, () -> service.authenticate(command("42")));
        verifyNoInteractions(accounts);
    }

    @Test
    void existingEmailIsReportedWithoutLinking() {
        when(accounts.resolve(any(), any(), any(), any()))
                .thenThrow(new SocialAccountStore.EmailAlreadyRegisteredException());
        assertError(Error.SOCIAL_EMAIL_ALREADY_REGISTERED, () -> service.authenticate(command("42")));
        verifyNoInteractions(sessions);
    }

    @Test
    void withdrawnOrUnlinkedAccountCannotCreateSession() {
        when(accounts.resolve(any(), any(), any(), any())).thenReturn(new LinkedAccount(1, uuid, false));
        when(accounts.createSessionIfLinked(any(), eq(identity), any())).thenReturn(Optional.empty());
        assertError(Error.SOCIAL_AUTHENTICATION_FAILED, () -> service.authenticate(command("42")));
        verifyNoInteractions(sessions);
    }

    @Test
    void storeFailureRemovesSessionThatMayHaveBeenWritten() {
        when(accounts.resolve(any(), any(), any(), any())).thenReturn(new LinkedAccount(1, uuid, false));
        when(accounts.createSessionIfLinked(any(), eq(identity), any()))
                .thenThrow(new SocialAccountStore.UnavailableException(new RuntimeException()));
        assertError(Error.SERVICE_UNAVAILABLE, () -> service.authenticate(command("42")));
        verify(sessions).logout(anyString());
    }

    private static SocialLoginCommand command(String providerAccountId) {
        return new SocialLoginCommand(SocialProvider.KAKAO, "token", providerAccountId, " 홍길동 ");
    }

    private static void assertError(Error expected, Runnable operation) {
        assertEquals(expected, assertThrows(LoginException.class, operation::run).error());
    }
}
