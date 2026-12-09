package com.kjh.auth.withdrawal.adapter.in.scheduling;

import com.kjh.auth.withdrawal.application.service.WithdrawalCleanupService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "auth.login.jwt.enabled", havingValue = "true")
public final class WithdrawalRetryScheduler {
    private final WithdrawalCleanupService cleanup;

    public WithdrawalRetryScheduler(WithdrawalCleanupService cleanup) {
        this.cleanup = cleanup;
    }

    @Scheduled(fixedDelayString = "${auth.withdrawal.retry-delay-ms:30000}")
    public void retry() {
        cleanup.retry();
    }
}
