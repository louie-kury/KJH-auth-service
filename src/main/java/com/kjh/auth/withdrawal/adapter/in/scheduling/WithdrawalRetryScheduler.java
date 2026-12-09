package com.kjh.auth.withdrawal.adapter.in.scheduling;

import com.kjh.auth.withdrawal.application.service.WithdrawalCleanupService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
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
