package com.kjh.auth.signup.adapter.in.scheduling;

import com.kjh.auth.signup.application.exception.CaregiverSignupException;
import com.kjh.auth.signup.application.port.in.RetryMemberProfilesUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "auth.member.retry-enabled", havingValue = "true", matchIfMissing = true)
public final class MemberProfileRetryScheduler {
    private static final Logger LOGGER = LoggerFactory.getLogger(MemberProfileRetryScheduler.class);
    private static final int BATCH_SIZE = 100;
    private final RetryMemberProfilesUseCase profiles;
    private long afterId;
    private long upperId;

    public MemberProfileRetryScheduler(RetryMemberProfilesUseCase profiles) {
        this.profiles = profiles;
    }

    @Scheduled(initialDelayString = "${auth.member.retry-delay-ms:15000}",
            fixedDelayString = "${auth.member.retry-delay-ms:15000}")
    public void retryPending() {
        try {
            var batch = profiles.retryAfter(afterId, upperId, BATCH_SIZE);
            afterId = batch.nextId();
            upperId = batch.upperId();
            if (batch.failures() > 0) {
                LOGGER.warn("Member profile retry could not commit {} attempts; retained for a later sweep",
                        batch.failures());
            }
        } catch (CaregiverSignupException exception) {
            LOGGER.warn("Member profile retry could not load pending accounts");
        }
    }
}
