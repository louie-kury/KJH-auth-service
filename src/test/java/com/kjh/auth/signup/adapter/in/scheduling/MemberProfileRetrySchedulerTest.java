package com.kjh.auth.signup.adapter.in.scheduling;

import com.kjh.auth.signup.application.exception.CaregiverSignupException;
import com.kjh.auth.signup.application.port.in.RetryMemberProfilesUseCase;
import com.kjh.auth.signup.application.port.in.RetryMemberProfilesUseCase.RetryBatch;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MemberProfileRetrySchedulerTest {
    @Test
    void keepsTheSweepBoundsAfterAFailureAndResetsThemOnlyWhenTheSweepCompletes() {
        var profiles = mock(RetryMemberProfilesUseCase.class);
        when(profiles.retryAfter(0, 0, 100)).thenReturn(new RetryBatch(100, 250, 0));
        when(profiles.retryAfter(100, 250, 100))
                .thenThrow(new CaregiverSignupException(CaregiverSignupException.Error.SERVICE_UNAVAILABLE))
                .thenReturn(new RetryBatch(200, 250, 0));
        when(profiles.retryAfter(200, 250, 100)).thenReturn(new RetryBatch(0, 0, 0));
        var scheduler = new MemberProfileRetryScheduler(profiles);

        for (int batch = 0; batch < 5; batch++) {
            scheduler.retryPending();
        }

        var order = inOrder(profiles);
        order.verify(profiles).retryAfter(0, 0, 100);
        order.verify(profiles, org.mockito.Mockito.times(2)).retryAfter(100, 250, 100);
        order.verify(profiles).retryAfter(200, 250, 100);
        order.verify(profiles).retryAfter(0, 0, 100);
        order.verifyNoMoreInteractions();
    }
}
