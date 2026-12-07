package com.kjh.auth.signup.application.service;

import com.kjh.auth.signup.application.exception.EmailVerificationException;
import com.kjh.auth.signup.application.exception.CaregiverSignupException;
import com.kjh.auth.signup.application.exception.EmailVerificationException.Error;
import com.kjh.auth.signup.application.port.out.SignupEmailProofStore;
import com.kjh.auth.signup.application.port.out.EmailLookupPort;
import com.kjh.auth.signup.application.port.out.VerificationCodeStore;
import com.kjh.auth.signup.application.port.out.VerificationEmailSender;
import com.kjh.auth.account.domain.Email;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SignupEmailVerificationServiceTest {

    @Test
    void revokesOnlyTheProofHashWithoutLookingUpAccountsOrChangingCodes() {
        var codes = mock(VerificationCodeStore.class);
        var proofs = mock(SignupEmailProofStore.class);
        var sender = mock(VerificationEmailSender.class);
        var accounts = mock(EmailLookupPort.class);
        var service = new SignupEmailVerificationService(codes, proofs, sender, accounts,
                Base64.getEncoder().encodeToString(new byte[32]));
        String proof = "A".repeat(43);

        service.revokeProof(proof);

        verify(proofs).revoke(eq(SignupEmailProofToken.digest(proof)));
        verifyNoMoreInteractions(proofs);
        verifyNoInteractions(codes, sender, accounts);
    }

    @Test
    void rejectsMalformedProofBeforeReachingAnyStore() {
        var codes = mock(VerificationCodeStore.class);
        var proofs = mock(SignupEmailProofStore.class);
        var sender = mock(VerificationEmailSender.class);
        var accounts = mock(EmailLookupPort.class);
        var service = new SignupEmailVerificationService(codes, proofs, sender, accounts,
                Base64.getEncoder().encodeToString(new byte[32]));

        for (String proof : new String[]{null, "", "A".repeat(42), "A".repeat(43) + " ", "!".repeat(43)}) {
            assertThatThrownBy(() -> service.revokeProof(proof))
                    .isInstanceOfSatisfying(CaregiverSignupException.class, exception ->
                            assertThat(exception.error()).isEqualTo(
                                    CaregiverSignupException.Error.EMAIL_VERIFICATION_PROOF_INVALID));
        }
        verifyNoInteractions(codes, proofs, sender, accounts);
    }

    @Test
    void reportsProofStoreFailureAndRequiresANewCode() {
        Email email = new Email("user@example.test");
        VerificationCodeStore codes = mock(VerificationCodeStore.class);
        SignupEmailProofStore proofs = mock(SignupEmailProofStore.class);
        VerificationEmailSender sender = mock(VerificationEmailSender.class);
        var service = new SignupEmailVerificationService(codes, proofs, sender, mock(EmailLookupPort.class),
                Base64.getEncoder().encodeToString(new byte[32]));
        when(codes.verify(eq(email), anyString(), anyString())).thenReturn(0L, -2L);
        doThrow(new EmailVerificationException(Error.SERVICE_UNAVAILABLE)).when(proofs).save(eq(email), any(byte[].class));

        assertThatThrownBy(() -> service.verifyCode(email, "123456"))
                .isInstanceOfSatisfying(EmailVerificationException.class, exception ->
                        assertThat(exception.error()).isEqualTo(Error.SERVICE_UNAVAILABLE));
        assertThatThrownBy(() -> service.verifyCode(email, "123456"))
                .isInstanceOfSatisfying(EmailVerificationException.class, exception ->
                        assertThat(exception.error()).isEqualTo(Error.CODE_UNAVAILABLE));
        verify(proofs).save(eq(email), any(byte[].class));
        verifyNoMoreInteractions(proofs);
    }

    @Test
    void sendsAndIssuesAProofForANewEmail() {
        Email email = new Email("new@example.test");
        var codes = mock(VerificationCodeStore.class);
        var proofs = mock(SignupEmailProofStore.class);
        var sender = mock(VerificationEmailSender.class);
        var accounts = mock(EmailLookupPort.class);
        var service = new SignupEmailVerificationService(codes, proofs, sender, accounts,
                Base64.getEncoder().encodeToString(new byte[32]));
        when(codes.activate(eq(email), anyString(), anyString())).thenReturn(true);

        service.sendCode(email);
        String proof = service.verifyCode(email, "123456");

        verify(sender).send(eq(email), anyString());
        assertThat(SignupEmailProofToken.isWellFormed(proof)).isTrue();
        verify(proofs).save(eq(email), eq(SignupEmailProofToken.digest(proof)));
    }

    @Test
    void blocksRegisteredEmailsAndLookupFailuresBeforeAnySideEffect() {
        Email email = new Email("existing@example.test");
        for (Error error : new Error[]{Error.EMAIL_ALREADY_EXISTS, Error.SERVICE_UNAVAILABLE}) {
            var codes = mock(VerificationCodeStore.class);
            var proofs = mock(SignupEmailProofStore.class);
            var sender = mock(VerificationEmailSender.class);
            var accounts = mock(EmailLookupPort.class);
            var service = new SignupEmailVerificationService(codes, proofs, sender, accounts,
                    Base64.getEncoder().encodeToString(new byte[32]));
            if (error == Error.EMAIL_ALREADY_EXISTS) {
                when(accounts.exists(email)).thenReturn(true);
            } else {
                when(accounts.exists(email)).thenThrow(new EmailVerificationException(error));
            }

            assertThatThrownBy(() -> service.sendCode(email))
                    .isInstanceOfSatisfying(EmailVerificationException.class,
                            exception -> assertThat(exception.error()).isEqualTo(error));
            assertThatThrownBy(() -> service.verifyCode(email, "123456"))
                    .isInstanceOfSatisfying(EmailVerificationException.class,
                            exception -> assertThat(exception.error()).isEqualTo(error));
            verifyNoInteractions(codes, proofs, sender);
        }
    }

    @Test
    void rechecksRegistrationAfterSendingTheCode() {
        Email email = new Email("new@example.test");
        var codes = mock(VerificationCodeStore.class);
        var proofs = mock(SignupEmailProofStore.class);
        var sender = mock(VerificationEmailSender.class);
        var accounts = mock(EmailLookupPort.class);
        var service = new SignupEmailVerificationService(codes, proofs, sender, accounts,
                Base64.getEncoder().encodeToString(new byte[32]));
        when(accounts.exists(email)).thenReturn(false, true);
        when(codes.activate(eq(email), anyString(), anyString())).thenReturn(true);

        service.sendCode(email);

        assertThatThrownBy(() -> service.verifyCode(email, "123456"))
                .isInstanceOfSatisfying(EmailVerificationException.class,
                        exception -> assertThat(exception.error()).isEqualTo(Error.EMAIL_ALREADY_EXISTS));
        verifyNoInteractions(proofs);
        verify(codes, org.mockito.Mockito.never()).verify(any(), anyString(), anyString());
    }
    @Test
    void exhaustedGlobalVerificationQuotaDoesNotReadAccountsOrCreateEmailKeys() {
        var codes = mock(VerificationCodeStore.class);
        var proofs = mock(SignupEmailProofStore.class);
        var sender = mock(VerificationEmailSender.class);
        var accounts = mock(EmailLookupPort.class);
        var service = new SignupEmailVerificationService(codes, proofs, sender, accounts,
                Base64.getEncoder().encodeToString(new byte[32]));
        when(codes.countVerificationRequest(anyString())).thenReturn(30L);
        assertThatThrownBy(service::countVerificationRequest)
                .isInstanceOfSatisfying(EmailVerificationException.class, exception -> {
                    assertThat(exception.error()).isEqualTo(Error.RATE_LIMITED);
                    assertThat(exception.retryAfterSeconds()).isEqualTo(30);
                });
        verify(codes).countVerificationRequest(anyString());
        verifyNoMoreInteractions(codes);
        verifyNoInteractions(proofs, sender, accounts);
    }
}
