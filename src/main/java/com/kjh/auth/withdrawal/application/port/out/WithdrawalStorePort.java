package com.kjh.auth.withdrawal.application.port.out;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public interface WithdrawalStorePort {
    // Locks account then credentials, authorizes, anonymizes and persists cleanup before committing.
    void withdraw(UUID accountId, Consumer<String> authorizePasswordHash);

    long pendingUpperId();

    List<PendingWithdrawal> pendingAfter(long afterId, long upperId, int limit);

    void completeCleanup(UUID accountId);

    record PendingWithdrawal(long id, UUID accountId) {}
}
