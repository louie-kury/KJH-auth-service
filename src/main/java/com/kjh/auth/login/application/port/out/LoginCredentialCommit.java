package com.kjh.auth.login.application.port.out;

import java.util.UUID;

public interface LoginCredentialCommit {
    /** Commits any replacement hash if the verified credentials are still current. */
    boolean commit(CommitRequest credentials);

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
