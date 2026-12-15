package com.kjh.auth.signup.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

import com.kjh.auth.account.domain.ProfileSetupStatus;
import com.kjh.auth.login.application.port.out.LoginPasswordVerifier;
import com.kjh.auth.signup.application.exception.CaregiverSignupException;
import com.kjh.auth.signup.application.port.in.dto.CaregiverSignupResult;
import com.kjh.auth.signup.application.port.out.MemberProfilePort;
import com.kjh.auth.signup.application.port.out.ProfileSetupStore;
import com.kjh.auth.signup.application.port.out.ProfileSetupStore.Setup;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

class MemberProfileSetupServiceLoginIdTest {
    private static final String UUID = "6f1c9a52-2d55-4b1e-9b8e-3c1f0a7d9e21";

    private final ProfileSetupStore store = mock(ProfileSetupStore.class);
    private final MemberProfilePort member = mock(MemberProfilePort.class);
    private final MemberProfileSetupService service =
            new MemberProfileSetupService(store, member, mock(LoginPasswordVerifier.class));

    @Test
    void passwordAccountRetrySendsItsLoginId() {
        stubStore(new Setup(UUID, "caregiver01", "a@example.com", "hash", "초코보호자",
                ProfileSetupStatus.PENDING, true));
        when(member.create(any(), any(), any())).thenReturn(ProfileSetupStatus.COMPLETED);

        service.retry(UUID);

        verify(member).create(UUID, "초코보호자", "caregiver01");
    }

    @Test
    void socialAccountRetrySendsNullLoginId() {
        stubStore(new Setup(UUID, null, "a@example.com", null, "초코보호자",
                ProfileSetupStatus.PENDING, true));
        when(member.create(any(), any(), any())).thenReturn(ProfileSetupStatus.COMPLETED);

        service.retry(UUID);

        verify(member).create(eq(UUID), eq("초코보호자"), isNull());
    }

    @Test
    void caregiverUncertainCreateStaysPendingForTheSweep() {
        stubStore(new Setup(UUID, "caregiver01", "a@example.com", "hash", "초코보호자",
                ProfileSetupStatus.PENDING, true));
        when(member.create(any(), any(), any())).thenReturn(ProfileSetupStatus.PENDING);

        var result = service.start(new CaregiverSignupResult(UUID, "caregiver01", "초코보호자", ProfileSetupStatus.PENDING));

        assertEquals(ProfileSetupStatus.PENDING, result.profileSetupStatus());
    }

    @Test
    void caregiverRejectedCreateIsStoredAndFailsSignup() {
        stubStore(new Setup(UUID, "caregiver01", "a@example.com", "hash", "초코보호자",
                ProfileSetupStatus.PENDING, true));
        when(member.create(any(), any(), any())).thenReturn(ProfileSetupStatus.REJECTED);

        var exception = assertThrows(CaregiverSignupException.class, () -> service.start(
                new CaregiverSignupResult(UUID, "caregiver01", "초코보호자", ProfileSetupStatus.PENDING)));

        assertEquals(CaregiverSignupException.Error.SERVICE_UNAVAILABLE, exception.error());
    }

    @Test
    void socialRejectedCreateStaysPending() {
        stubStore(new Setup(UUID, null, "a@example.com", null, "초코보호자",
                ProfileSetupStatus.PENDING, true));
        when(member.create(any(), any(), any())).thenReturn(ProfileSetupStatus.REJECTED);

        assertEquals(ProfileSetupStatus.PENDING, service.retry(UUID).profileSetupStatus());
    }

    @SuppressWarnings("unchecked")
    private void stubStore(Setup setup) {
        when(store.updateLocked(eq(UUID), any())).thenAnswer(invocation -> {
            Setup next = ((UnaryOperator<Setup>) invocation.getArgument(1)).apply(setup);
            return new CaregiverSignupResult(next.uuid(), next.loginId(), next.nickname(), next.status());
        });
    }
}
