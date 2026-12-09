package com.kjh.auth.withdrawal.application.service;

import com.kjh.auth.withdrawal.application.exception.WithdrawalException;
import com.kjh.auth.withdrawal.application.port.out.MemberWithdrawalPort;
import com.kjh.auth.withdrawal.application.port.out.WithdrawalStorePort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class WithdrawalCleanupService {
    private static final Logger LOGGER = LoggerFactory.getLogger(WithdrawalCleanupService.class);
    private final WithdrawalStorePort accounts;
    private final MemberWithdrawalPort member;
    private long afterId;
    private long upperId;

    public WithdrawalCleanupService(WithdrawalStorePort accounts, MemberWithdrawalPort member) {
        this.accounts = accounts;
        this.member = member;
    }

    public synchronized void retry() {
        try {
            if (upperId == 0) {
                upperId = accounts.pendingUpperId();
            }
            var pending = accounts.pendingAfter(afterId, upperId, 100);
            int failures = 0;
            for (var account : pending) {
                try {
                    if (member.withdrawProfile(account.accountId())) {
                        accounts.completeCleanup(account.accountId());
                    } else {
                        failures++;
                    }
                } catch (WithdrawalException exception) {
                    failures++;
                    LOGGER.warn("Member withdrawal acknowledgement failed ({})", exception.error());
                }
                afterId = account.id();
            }
            if (pending.size() < 100 || afterId >= upperId) {
                afterId = 0;
                upperId = 0;
            }
            if (failures > 0) {
                LOGGER.warn("Member withdrawal cleanup remains pending for {} account(s)", failures);
            }
        } catch (WithdrawalException exception) {
            LOGGER.warn("Member withdrawal retry lookup failed ({})", exception.error());
        }
    }
}
