package com.kjh.auth.application.service;

import com.kjh.auth.application.exception.CaregiverSignupException;
import com.kjh.auth.application.port.in.dto.CaregiverSignupCommand;
import com.kjh.auth.application.port.in.dto.CaregiverSignupResult;
import com.kjh.auth.application.port.out.CaregiverAccountStore;
import com.kjh.auth.application.port.out.PasswordHashPort;
import com.kjh.auth.application.port.out.SignupEmailProofConsumer;
import com.kjh.auth.domain.model.Email;
import com.kjh.auth.domain.model.Gender;
import com.kjh.auth.domain.model.LoginId;
import com.kjh.auth.domain.model.Nickname;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import java.util.concurrent.atomic.AtomicBoolean;

class CaregiverSignupServiceTest {
    private static final String PROOF = "A".repeat(43);
    private static final String PASSWORD_HASH = "hashed-password";
    private static final Email EMAIL = new Email("Keeper@example.test");
    private static final CaregiverSignupCommand COMMAND = new CaregiverSignupCommand(
            new LoginId("PawKeeper"), "홍길동", new Nickname("모모A"), "Paws Lead 324 Walks",
            "01012345678", Gender.FEMALE, LocalDate.of(2000, 2, 29), "서울시 테스트길 10", EMAIL, PROOF);

    private final SignupEmailProofConsumer proofs = mock(SignupEmailProofConsumer.class);
    private final PasswordHashPort passwords = mock(PasswordHashPort.class);
    private final CaregiverAccountStore accounts = mock(CaregiverAccountStore.class);
    private final CaregiverSignupService signup = new CaregiverSignupService(proofs, passwords, accounts);

    @Test
    void validatesEmailBoundProofAndConsumesOnlyAfterSaving() throws Exception {
        byte[] expectedHash = hashProof();
        when(proofs.isValid(eq(EMAIL), aryEq(expectedHash))).thenReturn(true);
        when(passwords.hash(COMMAND.password())).thenReturn(PASSWORD_HASH);
        var saved = new CaregiverSignupResult("b38578e2-ec43-48e0-bfae-d9c7baab1f32",
                COMMAND.loginId().value(), COMMAND.nickname().value());
        when(accounts.save(COMMAND, PASSWORD_HASH)).thenReturn(saved);

        assertThat(signup.signup(COMMAND)).isEqualTo(saved);

        var order = inOrder(proofs, passwords, accounts);
        order.verify(proofs).isValid(eq(EMAIL), aryEq(expectedHash));
        order.verify(passwords).hash(COMMAND.password());
        order.verify(accounts).save(COMMAND, PASSWORD_HASH);
        order.verify(proofs).consume(eq(EMAIL), aryEq(expectedHash));
    }

    @Test
    void rejectsUnavailableProofWithoutHashingOrSaving() throws Exception {
        when(proofs.isValid(eq(EMAIL), aryEq(hashProof()))).thenReturn(false);

        assertThatThrownBy(() -> signup.signup(COMMAND))
                .isInstanceOfSatisfying(CaregiverSignupException.class, exception ->
                        assertThat(exception.error()).isEqualTo(
                                CaregiverSignupException.Error.EMAIL_VERIFICATION_PROOF_INVALID));
        verifyNoInteractions(passwords, accounts);
    }

    @Test
    void rejectsMalformedProofWithoutConsultingAnyStoreOrHashing() {
        CaregiverSignupCommand malformed = new CaregiverSignupCommand(
                COMMAND.loginId(), COMMAND.name(), COMMAND.nickname(), COMMAND.password(), COMMAND.phoneNumber(),
                COMMAND.gender(), COMMAND.birthDate(), COMMAND.address(), COMMAND.email(), PROOF + " ");

        assertThatThrownBy(() -> signup.signup(malformed))
                .isInstanceOfSatisfying(CaregiverSignupException.class, exception ->
                        assertThat(exception.error()).isEqualTo(
                                CaregiverSignupException.Error.EMAIL_VERIFICATION_PROOF_INVALID));
        verifyNoInteractions(proofs, passwords, accounts);
    }

    @Test
    void permitsRetryWithTheSameProofAfterStorageFailure() throws Exception {
        byte[] expectedHash = hashProof();
        when(proofs.isValid(eq(EMAIL), aryEq(expectedHash))).thenReturn(true);
        when(passwords.hash(COMMAND.password())).thenReturn(PASSWORD_HASH);
        var saved = new CaregiverSignupResult("b38578e2-ec43-48e0-bfae-d9c7baab1f32",
                COMMAND.loginId().value(), COMMAND.nickname().value());
        when(accounts.save(COMMAND, PASSWORD_HASH))
                .thenThrow(new CaregiverSignupException(CaregiverSignupException.Error.SERVICE_UNAVAILABLE))
                .thenReturn(saved);

        assertThatThrownBy(() -> signup.signup(COMMAND))
                .isInstanceOfSatisfying(CaregiverSignupException.class, exception ->
                        assertThat(exception.error()).isEqualTo(CaregiverSignupException.Error.SERVICE_UNAVAILABLE));
        verify(proofs, never()).consume(eq(EMAIL), aryEq(expectedHash));
        assertThat(signup.signup(COMMAND)).isEqualTo(saved);

        var order = inOrder(proofs, passwords, accounts);
        order.verify(proofs).isValid(eq(EMAIL), aryEq(expectedHash));
        order.verify(passwords).hash(COMMAND.password());
        order.verify(accounts).save(COMMAND, PASSWORD_HASH);
        order.verify(proofs).isValid(eq(EMAIL), aryEq(expectedHash));
        order.verify(passwords).hash(COMMAND.password());
        order.verify(accounts).save(COMMAND, PASSWORD_HASH);
        order.verify(proofs).consume(eq(EMAIL), aryEq(expectedHash));
        order.verifyNoMoreInteractions();
    }

    @Test
    void doesNotConsumeProofWhenHashingFails() throws Exception {
        byte[] expectedHash = hashProof();
        when(proofs.isValid(eq(EMAIL), aryEq(expectedHash))).thenReturn(true);
        when(passwords.hash(COMMAND.password())).thenThrow(new IllegalStateException("Hashing unavailable"));

        assertThatThrownBy(() -> signup.signup(COMMAND)).isInstanceOf(IllegalStateException.class);

        verify(proofs, never()).consume(eq(EMAIL), aryEq(expectedHash));
        verifyNoInteractions(accounts);
    }

    @Test
    void signupAlreadyValidatedBeforeRevocationCanFinishButLaterSignupIsRejected() throws Exception {
        byte[] expectedHash = hashProof();
        var available = new AtomicBoolean(true);
        when(proofs.isValid(eq(EMAIL), aryEq(expectedHash))).thenAnswer(call -> available.get());
        when(passwords.hash(COMMAND.password())).thenAnswer(call -> {
            available.set(false);
            return PASSWORD_HASH;
        });
        var saved = new CaregiverSignupResult("b38578e2-ec43-48e0-bfae-d9c7baab1f32",
                COMMAND.loginId().value(), COMMAND.nickname().value());
        when(accounts.save(COMMAND, PASSWORD_HASH)).thenReturn(saved);

        assertThat(signup.signup(COMMAND)).isEqualTo(saved);
        assertThatThrownBy(() -> signup.signup(COMMAND))
                .isInstanceOfSatisfying(CaregiverSignupException.class, exception ->
                        assertThat(exception.error()).isEqualTo(
                                CaregiverSignupException.Error.EMAIL_VERIFICATION_PROOF_INVALID));

        verify(accounts).save(COMMAND, PASSWORD_HASH);
    }

    private static byte[] hashProof() throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(PROOF.getBytes(StandardCharsets.US_ASCII));
    }
}
