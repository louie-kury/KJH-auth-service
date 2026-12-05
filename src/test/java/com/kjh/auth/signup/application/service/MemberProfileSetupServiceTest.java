package com.kjh.auth.signup.application.service;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.Gender;
import com.kjh.auth.account.domain.LoginId;
import com.kjh.auth.account.domain.Nickname;
import com.kjh.auth.account.domain.ProfileSetupStatus;
import com.kjh.auth.login.application.port.out.LoginPasswordVerifier;
import com.kjh.auth.signup.application.exception.CaregiverSignupException;
import com.kjh.auth.signup.application.port.in.dto.CaregiverSignupCommand;
import com.kjh.auth.signup.application.port.in.dto.CaregiverSignupResult;
import com.kjh.auth.signup.application.port.out.MemberProfilePort;
import com.kjh.auth.signup.application.port.out.ProfileSetupStore;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MemberProfileSetupServiceTest {
    private final MemoryStore store = new MemoryStore();
    private final MemberProfilePort member = mock(MemberProfilePort.class);
    private final LoginPasswordVerifier passwords = mock(LoginPasswordVerifier.class);
    private final MemberProfileSetupService service = new MemberProfileSetupService(store, member, passwords);

    @Test
    void retriesAfterLostResponseAndRestartWithTheSameUuidAndNickname() {
        when(member.create(store.setup.uuid(), "Original")).thenReturn(ProfileSetupStatus.PENDING,
                ProfileSetupStatus.COMPLETED);
        assertThat(service.retry(store.setup.uuid()).profileSetupStatus()).isEqualTo(ProfileSetupStatus.PENDING);
        var restarted = new MemberProfileSetupService(store, member, passwords);
        assertThat(restarted.retry(store.setup.uuid()).profileSetupStatus()).isEqualTo(ProfileSetupStatus.COMPLETED);
        restarted.retry(store.setup.uuid());
        verify(member, times(2)).create(store.setup.uuid(), "Original");
    }

    @Test
    void conflictCommitsBefore409AndResumeNeedsNoProofOrNewAccount() {
        when(member.create(store.setup.uuid(), "Original")).thenReturn(ProfileSetupStatus.NICKNAME_CONFLICT);
        assertThatThrownBy(() -> service.start(new CaregiverSignupResult(store.setup.uuid(), "User123", "Original")))
                .isInstanceOf(CaregiverSignupException.class);
        assertThat(store.setup.status()).isEqualTo(ProfileSetupStatus.NICKNAME_CONFLICT);
        service.retry(store.setup.uuid());
        verify(member, times(1)).create(store.setup.uuid(), "Original");
        when(passwords.matches("Example password 123", "hash")).thenReturn(true);
        when(member.create(store.setup.uuid(), "Changed")).thenReturn(ProfileSetupStatus.COMPLETED);
        var result = service.resume(command("Changed")).orElseThrow();
        assertThat(result.uuid()).isEqualTo(store.setup.uuid());
        assertThat(result.nickname()).isEqualTo("Changed");
        assertThat(result.profileSetupStatus()).isEqualTo(ProfileSetupStatus.COMPLETED);
    }

    @Test
    void pendingResumeCannotChangeAnUncertainCreatesNickname() {
        when(passwords.matches("Example password 123", "hash")).thenReturn(true);
        when(member.create(store.setup.uuid(), "Original")).thenReturn(ProfileSetupStatus.COMPLETED);
        assertThat(service.resume(command("Changed")).orElseThrow().nickname()).isEqualTo("Original");
        verify(member).create(store.setup.uuid(), "Original");
    }

    @Test
    void rejectsIneligibleResumeWithoutCheckingPasswordOrCallingMember() {
        for (SetupCase value : List.of(new SetupCase("other@example.test", true, ProfileSetupStatus.PENDING),
                new SetupCase("user@example.test", false, ProfileSetupStatus.PENDING),
                new SetupCase("user@example.test", true, ProfileSetupStatus.COMPLETED),
                new SetupCase("other@example.test", true, ProfileSetupStatus.NICKNAME_CONFLICT),
                new SetupCase("user@example.test", false, ProfileSetupStatus.NICKNAME_CONFLICT))) {
            var original = new ProfileSetupStore.Setup(store.setup.uuid(), "User123", value.email(), "hash",
                    "Original", value.status(), value.active());
            store.setup = original;
            assertThatThrownBy(() -> service.resume(command("Changed")))
                    .isInstanceOfSatisfying(CaregiverSignupException.class, ex -> assertThat(ex.error())
                            .isEqualTo(CaregiverSignupException.Error.LOGIN_ID_ALREADY_EXISTS));
            assertThat(store.setup).isEqualTo(original);
        }
        verifyNoInteractions(passwords, member);
    }

    @Test
    void rejectsWrongPasswordForEligiblePendingAndConflictedAccounts() {
        for (ProfileSetupStatus status : List.of(ProfileSetupStatus.PENDING, ProfileSetupStatus.NICKNAME_CONFLICT)) {
            store.setup = store.setup.withProfile("Original", status);
            assertThatThrownBy(() -> service.resume(command("Changed")))
                    .isInstanceOfSatisfying(CaregiverSignupException.class, ex -> assertThat(ex.error())
                            .isEqualTo(CaregiverSignupException.Error.LOGIN_ID_ALREADY_EXISTS));
            assertThat(store.setup.status()).isEqualTo(status);
            assertThat(store.setup.nickname()).isEqualTo("Original");
        }
        verify(passwords, times(2)).matches("Example password 123", "hash");
        verifyNoInteractions(member);
    }

    @Test
    void retryBatchContinuesAfterOneAccountFailsAndAdvancesTheCursor() {
        ProfileSetupStore batchStore = mock(ProfileSetupStore.class);
        when(batchStore.pendingAfter(0, 30, 2)).thenReturn(List.of(
                new ProfileSetupStore.PendingAccount(10, "first"),
                new ProfileSetupStore.PendingAccount(20, "second")));
        when(batchStore.updateLocked(eq("first"), any())).thenThrow(
                new CaregiverSignupException(CaregiverSignupException.Error.SERVICE_UNAVAILABLE));
        when(batchStore.pendingUpperId()).thenReturn(30L);
        var batchService = new MemberProfileSetupService(batchStore, member, passwords);
        var result = batchService.retryAfter(0, 0, 2);
        assertThat(result.nextId()).isEqualTo(20);
        assertThat(result.failures()).isEqualTo(1);
        verify(batchStore).updateLocked(eq("second"), any());
        when(batchStore.pendingAfter(20, 30, 2)).thenReturn(List.of());
        assertThat(batchService.retryAfter(20, 30, 2).nextId()).isZero();
    }

    private CaregiverSignupCommand command(String nickname) {
        return new CaregiverSignupCommand(new LoginId("User123"), "홍길동", new Nickname(nickname),
                "Example password 123", "01012345678", Gender.UNKNOWN, LocalDate.of(2000, 1, 1),
                "서울", new Email("user@example.test"), null);
    }

    private record SetupCase(String email, boolean active, ProfileSetupStatus status) {
    }

    private static final class MemoryStore implements ProfileSetupStore {
        private Setup setup = new Setup(UUID.randomUUID().toString(), "User123", "user@example.test", "hash",
                "Original", ProfileSetupStatus.PENDING, true);

        @Override
        public Optional<String> findUuidByLoginId(String loginId) {
            return Optional.of(setup.uuid());
        }

        @Override
        public synchronized CaregiverSignupResult updateLocked(String uuid, UnaryOperator<Setup> operation) {
            setup = operation.apply(setup);
            return new CaregiverSignupResult(uuid, setup.loginId(), setup.nickname(), setup.status());
        }

        @Override
        public long pendingUpperId() {
            return 0;
        }

        @Override
        public List<PendingAccount> pendingAfter(long afterId, long upperId, int limit) {
            return List.of();
        }
    }
}
