package com.kjh.auth.login.application.port.out;

import com.kjh.auth.login.domain.SessionStatus;
import java.time.Instant;
import java.util.UUID;

public interface SessionStorePort {
    /** Saves a new token hash with its original expiration. A conflicting hash must remain unchanged. */
    boolean create(UUID accountId, UUID sessionId, String tokenHash, Instant expiresAt);

    SessionStatus check(UUID accountId, UUID sessionId);

    void logout(String tokenHash);

    /** Ends every active session for the account, preserving token expiration and inactive history. */
    void revokeAll(UUID accountId);

    final class UnavailableException extends RuntimeException {
        public UnavailableException() {
        }

        public UnavailableException(Throwable cause) {
            super(cause);
        }
    }
}
