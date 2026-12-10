package com.kjh.auth.recovery.application.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.LoginId;
import com.kjh.auth.recovery.application.exception.PasswordResetException;
import com.kjh.auth.recovery.application.exception.PasswordResetException.Error;
import com.kjh.auth.recovery.application.port.out.PasswordResetAccountLookup;
import com.kjh.auth.recovery.application.port.out.PasswordResetCodeStore;
import com.kjh.auth.recovery.application.port.out.PasswordResetEmailSender;
import com.kjh.auth.recovery.application.port.out.RecoveryRequestLimiter;
import com.kjh.auth.recovery.application.port.out.PasswordResetCommitPort;
import com.kjh.auth.common.application.port.out.PasswordHashPort;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class PasswordResetServiceTest {
    private final PasswordResetAccountLookup accounts = mock(PasswordResetAccountLookup.class);
    private final PasswordResetCodeStore codes = mock(PasswordResetCodeStore.class);
    private final PasswordResetEmailSender sender = mock(PasswordResetEmailSender.class);
    private final RecoveryRequestLimiter limiter = mock(RecoveryRequestLimiter.class);
    private final PasswordResetCommitPort commits = mock(PasswordResetCommitPort.class);
    private final PasswordHashPort passwords = mock(PasswordHashPort.class);
    private final PasswordResetSecrets secrets = new PasswordResetSecrets(
            Base64.getEncoder().encodeToString(new byte[32]));
    private final PasswordResetService service = new PasswordResetService(
            accounts, codes, sender, limiter, secrets, commits, passwords);
    private final UUID accountId = UUID.randomUUID();
    private final LoginId loginId = new LoginId("guardian1");
    private final Email email = new Email("guardian@example.com");

    @BeforeEach
    void setup() {
        when(accounts.find(loginId, email)).thenReturn(Optional.of(accountId));
        when(codes.reserve(eq(email), anyString(), anyString())).thenReturn(true);
        when(codes.activate(eq(email), anyString(), anyString())).thenReturn(true);
    }

    @Test
    void reservesDigestThenSendsCodeAndActivatesIt() {
        service.countSendRequest();
        service.sendCode(loginId, email);
        var code = ArgumentCaptor.forClass(String.class);
        var issuance = ArgumentCaptor.forClass(String.class);
        var digest = ArgumentCaptor.forClass(String.class);
        var order = inOrder(limiter, accounts, codes, sender);
        order.verify(limiter).countGlobalRequest();
        order.verify(limiter).countEmailRequest(email);
        order.verify(accounts).find(loginId, email);
        order.verify(codes).reserve(eq(email), issuance.capture(), digest.capture());
        order.verify(sender).send(eq(email), code.capture());
        order.verify(codes).activate(email, issuance.getValue(), digest.getValue());
        assertTrue(code.getValue().matches("[0-9]{6}"));
        assertEquals(secrets.codeDigest(accountId, loginId, email, code.getValue()), digest.getValue());
        assertNotEquals(code.getValue(), digest.getValue());
    }

    @Test
    void unmatchedAccountIsLimitedButNeverReceivesCode() {
        when(accounts.find(loginId, email)).thenReturn(Optional.empty());
        service.sendCode(loginId, email);
        verify(limiter).countEmailRequest(email);
        verifyNoInteractions(codes, sender);
    }

    @Test
    void deliveryFailureCancelsReservationAndKeepsAcceptance() {
        doThrow(new PasswordResetException(Error.SERVICE_UNAVAILABLE)).when(sender).send(eq(email), anyString());
        assertDoesNotThrow(() -> service.sendCode(loginId, email));
        verify(codes).cancel(eq(email), anyString());
        verify(codes, never()).activate(any(), anyString(), anyString());
    }

    @Test
    void storageAndCleanupFailureKeepAcceptance() {
        when(codes.reserve(eq(email), anyString(), anyString()))
                .thenThrow(new PasswordResetException(Error.SERVICE_UNAVAILABLE));
        doThrow(new PasswordResetException(Error.SERVICE_UNAVAILABLE)).when(codes).cancel(eq(email), anyString());
        assertDoesNotThrow(() -> service.sendCode(loginId, email));
        verifyNoInteractions(sender);
    }

    @Test
    void digestBindsAccountLoginIdEmailAndPurposeAndNormalizesLoginCase() {
        String digest = secrets.codeDigest(accountId, loginId, email, "123456");
        assertEquals(digest, secrets.codeDigest(accountId, new LoginId("GUARDIAN1"), email, "123456"));
        assertNotEquals(digest, secrets.codeDigest(UUID.randomUUID(), loginId, email, "123456"));
        assertNotEquals(digest, secrets.codeDigest(accountId, new LoginId("guardian2"), email, "123456"));
        assertNotEquals(digest, secrets.codeDigest(accountId, loginId, new Email("other@example.com"), "123456"));
        assertThrows(IllegalArgumentException.class, () -> new PasswordResetSecrets("bad-key"));
    }

    @Test
    void verificationReturnsOnlyTokenAndPersistsOnlyItsDigest() {
        when(codes.verify(anyString(), anyString(), any())).thenReturn(true);
        service.countVerificationRequest();
        String token = service.verifyCode(loginId, email, "123456");
        assertTrue(token.matches("[A-Za-z0-9_-]{43}"));
        assertEquals(32, Base64.getUrlDecoder().decode(token).length);
        verify(codes).countVerificationRequest();
        verify(codes).verify(secrets.codeDigest(accountId, loginId, email, "123456"),
                PasswordResetSecrets.tokenDigest(token), new PasswordResetCodeStore.Grant(accountId, loginId, email));
    }

    @Test
    void invalidAndUnmatchedAccountBothReturnSameVerificationError() {
        var first = assertThrows(PasswordResetException.class, () -> service.verifyCode(loginId, email, "123456"));
        when(accounts.find(loginId, email)).thenReturn(Optional.empty());
        var second = assertThrows(PasswordResetException.class, () -> service.verifyCode(loginId, email, "123456"));
        assertEquals(Error.INVALID_RESET_CODE, first.error());
        assertEquals(first.error(), second.error());
        verify(codes).verify(eq(secrets.codeDigest(new UUID(0, 0), loginId, email, "123456")), anyString(), any());
    }

    @Test
    void resetConsumesGrantBeforeHashingAndCommitsNormalizedPassword() {
        String token = secrets.newToken();
        String digest = PasswordResetSecrets.tokenDigest(token);
        var grant = new PasswordResetCodeStore.Grant(accountId, loginId, email);
        when(codes.findGrant(digest)).thenReturn(Optional.of(grant));
        when(codes.consumeGrant(digest, grant)).thenReturn(true);
        when(passwords.hash(anyString())).thenReturn("new-hash");
        service.resetPassword(token, "A".repeat(14) + "e\u0301", "A".repeat(14) + "\u00e9");
        var order = inOrder(codes, passwords, commits);
        order.verify(codes).findGrant(digest);
        order.verify(codes).consumeGrant(digest, grant);
        order.verify(passwords).hash("A".repeat(14) + "\u00e9");
        order.verify(commits).reset(grant, "new-hash");
    }

    @Test
    void invalidPasswordOrConfirmationPreservesToken() {
        String token = secrets.newToken();
        for (String password : new String[]{"short", " ".repeat(15), "a".repeat(65), "valid-password\n"}) {
            var error = assertThrows(PasswordResetException.class,
                    () -> service.resetPassword(token, password, password));
            assertEquals(Error.INVALID_PASSWORD, error.error());
        }
        assertEquals(Error.INVALID_PASSWORD, assertThrows(PasswordResetException.class,
                () -> service.resetPassword(token, "valid-password-123", "different-password")).error());
        verifyNoInteractions(codes, passwords, commits);
    }

    @Test
    void passwordMatchingLoginIdPreservesToken() {
        String token = secrets.newToken();
        when(codes.findGrant(anyString())).thenReturn(Optional.of(new PasswordResetCodeStore.Grant(
                accountId, new LoginId("abcdefghijklmnop"), email)));
        assertEquals(Error.INVALID_PASSWORD, assertThrows(PasswordResetException.class,
                () -> service.resetPassword(token, "ABCDEFGHIJKLMNOP", "ABCDEFGHIJKLMNOP")).error());
        verify(codes, never()).consumeGrant(anyString(), any());
        verifyNoInteractions(passwords, commits);
    }

    @Test
    void malformedExpiredAndRacedTokenNeverHashOrCommit() {
        assertEquals(Error.INVALID_RESET_TOKEN, assertThrows(PasswordResetException.class,
                () -> service.resetPassword("not-a-token", "valid-password-123", "valid-password-123")).error());
        String token = secrets.newToken();
        when(codes.findGrant(anyString())).thenReturn(Optional.empty());
        assertEquals(Error.INVALID_RESET_TOKEN, assertThrows(PasswordResetException.class,
                () -> service.resetPassword(token, "valid-password-123", "valid-password-123")).error());
        when(codes.findGrant(anyString())).thenReturn(Optional.of(new PasswordResetCodeStore.Grant(
                accountId, loginId, email)));
        assertEquals(Error.INVALID_RESET_TOKEN, assertThrows(PasswordResetException.class,
                () -> service.resetPassword(token, "valid-password-123", "valid-password-123")).error());
        verifyNoInteractions(passwords, commits);
    }

    @Test
    void hashingFailureIsUnavailableAndNeverCommitsConsumedToken() {
        String token = secrets.newToken();
        when(codes.findGrant(anyString())).thenReturn(Optional.of(new PasswordResetCodeStore.Grant(
                accountId, loginId, email)));
        when(codes.consumeGrant(anyString(), any())).thenReturn(true);
        when(passwords.hash(anyString())).thenThrow(new IllegalStateException("hash unavailable"));
        assertEquals(Error.SERVICE_UNAVAILABLE, assertThrows(PasswordResetException.class,
                () -> service.resetPassword(token, "valid-password-123", "valid-password-123")).error());
        verifyNoInteractions(commits);
    }
}
