package com.kjh.auth.signup.application.service;

import com.kjh.auth.signup.application.exception.CaregiverSignupException;
import com.kjh.auth.signup.application.port.in.dto.CaregiverSignupCommand;
import com.kjh.auth.signup.application.port.in.dto.CaregiverSignupResult;
import com.kjh.auth.signup.application.port.out.CaregiverAccountStore;
import com.kjh.auth.common.application.port.out.PasswordHashPort;
import com.kjh.auth.signup.application.port.out.SignupEmailProofConsumer;
import com.kjh.auth.signup.domain.exception.InvalidBirthDateException;
import com.kjh.auth.account.domain.Account;
import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.Gender;
import com.kjh.auth.account.domain.LoginId;
import com.kjh.auth.account.domain.Nickname;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.ArgumentCaptor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.times;

class CaregiverSignupServiceTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-29T15:30:00Z"), ZoneId.of("Asia/Seoul"));
    private static final LocalDate TODAY_IN_SEOUL = LocalDate.of(2026, 11, 30);
    private static final String PROOF = "A".repeat(43);
    private static final String PASSWORD_HASH = "hashed-password";
    private static final Email EMAIL = new Email("Keeper@example.test");
    private static final CaregiverSignupCommand COMMAND = new CaregiverSignupCommand(
            new LoginId("PawKeeper"), "홍길동", new Nickname("모모A"), "Paws Lead 324 Walks",
            "01012345678", Gender.FEMALE, TODAY_IN_SEOUL, "서울시 테스트길 10", EMAIL, PROOF);

    private final SignupEmailProofConsumer proofs = mock(SignupEmailProofConsumer.class);
    private final PasswordHashPort passwords = mock(PasswordHashPort.class);
    private final CaregiverAccountStore accounts = mock(CaregiverAccountStore.class);
    private final MemberProfileSetupService profiles = mock(MemberProfileSetupService.class);
    private final CaregiverSignupService signup = new CaregiverSignupService(proofs, passwords, accounts, CLOCK, profiles);

    @BeforeEach
    void prepareProfiles() {
        when(profiles.start(any())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void acceptsSeoulTodayAndConsumesEmailBoundProofOnlyAfterSaving() throws Exception {
        byte[] expectedHash = hashProof();
        when(proofs.claim(eq(EMAIL), aryEq(expectedHash), anyString())).thenReturn(true);
        when(passwords.hash(COMMAND.password())).thenReturn(PASSWORD_HASH);
        var saved = new CaregiverSignupResult("b38578e2-ec43-48e0-bfae-d9c7baab1f32",
                COMMAND.loginId().value(), COMMAND.nickname().value());
        when(accounts.save(any(Account.class), eq(COMMAND.loginId()), eq(COMMAND.nickname()), eq(PASSWORD_HASH)))
                .thenReturn(saved);

        assertThat(signup.signup(COMMAND)).isEqualTo(saved);

        var order = inOrder(proofs, passwords, accounts);
        var owner = ArgumentCaptor.forClass(String.class);
        order.verify(proofs).claim(eq(EMAIL), aryEq(expectedHash), owner.capture());
        order.verify(passwords).hash(COMMAND.password());
        var account = ArgumentCaptor.forClass(Account.class);
        order.verify(accounts).save(account.capture(), eq(COMMAND.loginId()), eq(COMMAND.nickname()), eq(PASSWORD_HASH));
        order.verify(proofs).consume(eq(EMAIL), aryEq(expectedHash), eq(owner.getValue()));
        assertThat(account.getValue()).satisfies(created -> {
            assertThat(created.uuid()).isNotNull();
            assertThat(created.email()).isEqualTo(EMAIL);
            assertThat(created.birthDate()).isEqualTo(TODAY_IN_SEOUL);
            assertThat(created.status()).isEqualTo("ACTIVE");
            assertThat(created.termsAgreed()).isTrue();
            assertThat(created.userType()).isEqualTo("CAREGIVER");
        });
    }

    @Test
    void rejectsFutureBirthDateBeforeClaimingProof() {
        var tomorrow = new CaregiverSignupCommand(
                COMMAND.loginId(), COMMAND.name(), COMMAND.nickname(), COMMAND.password(), COMMAND.phoneNumber(),
                COMMAND.gender(), TODAY_IN_SEOUL.plusDays(1), COMMAND.address(), COMMAND.email(), PROOF);

        assertThatThrownBy(() -> signup.signup(tomorrow)).isInstanceOf(InvalidBirthDateException.class);
        verifyNoInteractions(proofs, passwords, accounts);
    }

    @Test
    void rejectsUnavailableProofWithoutHashingOrSaving() throws Exception {
        when(proofs.claim(eq(EMAIL), aryEq(hashProof()), anyString())).thenReturn(false);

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
        when(proofs.claim(eq(EMAIL), aryEq(expectedHash), anyString())).thenReturn(true);
        when(passwords.hash(COMMAND.password())).thenReturn(PASSWORD_HASH);
        var saved = new CaregiverSignupResult("b38578e2-ec43-48e0-bfae-d9c7baab1f32",
                COMMAND.loginId().value(), COMMAND.nickname().value());
        when(accounts.save(any(Account.class), eq(COMMAND.loginId()), eq(COMMAND.nickname()), eq(PASSWORD_HASH)))
                .thenThrow(new CaregiverSignupException(CaregiverSignupException.Error.SERVICE_UNAVAILABLE))
                .thenReturn(saved);

        assertThatThrownBy(() -> signup.signup(COMMAND))
                .isInstanceOfSatisfying(CaregiverSignupException.class, exception ->
                        assertThat(exception.error()).isEqualTo(CaregiverSignupException.Error.SERVICE_UNAVAILABLE));
        verify(proofs, never()).consume(eq(EMAIL), aryEq(expectedHash), anyString());
        assertThat(signup.signup(COMMAND)).isEqualTo(saved);

        var order = inOrder(proofs, passwords, accounts);
        order.verify(proofs).claim(eq(EMAIL), aryEq(expectedHash), anyString());
        order.verify(passwords).hash(COMMAND.password());
        order.verify(accounts).save(any(Account.class), eq(COMMAND.loginId()), eq(COMMAND.nickname()), eq(PASSWORD_HASH));
        order.verify(proofs).release(aryEq(expectedHash), anyString());
        order.verify(proofs).claim(eq(EMAIL), aryEq(expectedHash), anyString());
        order.verify(passwords).hash(COMMAND.password());
        order.verify(accounts).save(any(Account.class), eq(COMMAND.loginId()), eq(COMMAND.nickname()), eq(PASSWORD_HASH));
        order.verify(proofs).consume(eq(EMAIL), aryEq(expectedHash), anyString());
        order.verifyNoMoreInteractions();
    }

    @Test
    void doesNotConsumeProofWhenHashingFails() throws Exception {
        byte[] expectedHash = hashProof();
        when(proofs.claim(eq(EMAIL), aryEq(expectedHash), anyString())).thenReturn(true);
        when(passwords.hash(COMMAND.password())).thenThrow(new IllegalStateException("Hashing unavailable"));

        assertThatThrownBy(() -> signup.signup(COMMAND)).isInstanceOf(IllegalStateException.class);

        verify(proofs, never()).consume(eq(EMAIL), aryEq(expectedHash), anyString());
        verify(proofs).release(aryEq(expectedHash), anyString());
        verifyNoInteractions(accounts);
    }

    @Test
    void simultaneousSubmissionsHashAndSaveOnlyOnce() throws Exception {
        var claimed = new AtomicBoolean();
        var hashing = new CountDownLatch(1);
        var finishHashing = new CountDownLatch(1);
        when(proofs.claim(eq(EMAIL), aryEq(hashProof()), anyString())).thenAnswer(call -> {
            if (!claimed.compareAndSet(false, true)) {
                throw new CaregiverSignupException(CaregiverSignupException.Error.SERVICE_UNAVAILABLE);
            }
            return true;
        });
        when(passwords.hash(COMMAND.password())).thenAnswer(call -> {
            hashing.countDown();
            assertThat(finishHashing.await(5, TimeUnit.SECONDS)).isTrue();
            return PASSWORD_HASH;
        });
        var saved = new CaregiverSignupResult("b38578e2-ec43-48e0-bfae-d9c7baab1f32",
                COMMAND.loginId().value(), COMMAND.nickname().value());
        when(accounts.save(any(Account.class), eq(COMMAND.loginId()), eq(COMMAND.nickname()), eq(PASSWORD_HASH)))
                .thenReturn(saved);
        var executor = Executors.newSingleThreadExecutor();
        try {
            var first = executor.submit(() -> signup.signup(COMMAND));
            assertThat(hashing.await(5, TimeUnit.SECONDS)).isTrue();
            assertThatThrownBy(() -> signup.signup(COMMAND))
                    .isInstanceOfSatisfying(CaregiverSignupException.class, exception ->
                            assertThat(exception.error()).isEqualTo(CaregiverSignupException.Error.SERVICE_UNAVAILABLE));
            finishHashing.countDown();
            assertThat(first.get(5, TimeUnit.SECONDS)).isEqualTo(saved);
            verify(passwords, times(1)).hash(COMMAND.password());
            verify(accounts, times(1)).save(any(Account.class), eq(COMMAND.loginId()),
                    eq(COMMAND.nickname()), eq(PASSWORD_HASH));
        } finally {
            finishHashing.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void signupAlreadyValidatedBeforeRevocationCanFinishButLaterSignupIsRejected() throws Exception {
        byte[] expectedHash = hashProof();
        var available = new AtomicBoolean(true);
        when(proofs.claim(eq(EMAIL), aryEq(expectedHash), anyString())).thenAnswer(call -> available.get());
        when(passwords.hash(COMMAND.password())).thenAnswer(call -> {
            available.set(false);
            return PASSWORD_HASH;
        });
        var saved = new CaregiverSignupResult("b38578e2-ec43-48e0-bfae-d9c7baab1f32",
                COMMAND.loginId().value(), COMMAND.nickname().value());
        when(accounts.save(any(Account.class), eq(COMMAND.loginId()), eq(COMMAND.nickname()), eq(PASSWORD_HASH)))
                .thenReturn(saved);

        assertThat(signup.signup(COMMAND)).isEqualTo(saved);
        assertThatThrownBy(() -> signup.signup(COMMAND))
                .isInstanceOfSatisfying(CaregiverSignupException.class, exception ->
                        assertThat(exception.error()).isEqualTo(
                                CaregiverSignupException.Error.EMAIL_VERIFICATION_PROOF_INVALID));

        verify(accounts).save(any(Account.class), eq(COMMAND.loginId()), eq(COMMAND.nickname()), eq(PASSWORD_HASH));
    }

    private static byte[] hashProof() throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(PROOF.getBytes(StandardCharsets.US_ASCII));
    }
}
