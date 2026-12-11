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

    /**
     * {@code socialOnly} is true only when, under the account lock, no login_credential row exists and a
     * social_auth link does. A credential row with a NULL hash is never social-only.
     */
    record StoredCredentials(String passwordHash, boolean socialOnly) {
        @Override
        public String toString() {
            return "StoredCredentials[socialOnly=" + socialOnly + "]";
        }
    }
}
