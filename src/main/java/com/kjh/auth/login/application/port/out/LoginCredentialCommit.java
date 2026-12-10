package com.kjh.auth.login.application.port.out;

import java.util.UUID;
import java.util.Optional;
import java.util.function.BooleanSupplier;

public interface LoginCredentialCommit {
    /** Commits any replacement hash if the verified credentials are still current. */
    boolean commit(CommitRequest credentials);

    /** Creates the session while holding the account/credential locks; empty rejects stale credentials. */
    Optional<Boolean> createSessionIfCurrent(CommitRequest credentials, BooleanSupplier createSession);

    record CommitRequest(long accountId, UUID accountUuid, String verifiedPasswordHash,
                         String replacementPasswordHash) {
        @Override
        public String toString() {
            return "CommitRequest[rehashRequired=" + (replacementPasswordHash != null) + "]";
        }
    }

    final class UnavailableException extends RuntimeException {
        public UnavailableException(Throwable cause) {
            super(cause);
        }
    }
}
