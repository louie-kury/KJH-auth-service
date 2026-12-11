package com.kjh.auth.withdrawal.application.port.out;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public interface WithdrawalStorePort {
    // Locks account then credentials, authorizes, anonymizes and persists cleanup before committing.
    void withdraw(UUID accountId, Consumer<StoredCredentials> authorize);

    long pendingUpperId();

    List<PendingWithdrawal> pendingAfter(long afterId, long upperId, int limit);

    void completeCleanup(UUID accountId);

    record PendingWithdrawal(long id, UUID accountId) {}

    /** {@code passwordHash} is null without a login credential; {@code socialLinked} reads social_auth under the lock. */
    record StoredCredentials(String passwordHash, boolean socialLinked) {
        @Override
        public String toString() {
            return "StoredCredentials[socialLinked=" + socialLinked + "]";
        }
    }
}
