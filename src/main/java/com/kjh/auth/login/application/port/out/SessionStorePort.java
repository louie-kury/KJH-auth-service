package com.kjh.auth.login.application.port.out;

import com.kjh.auth.login.domain.SessionStatus;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface SessionStorePort {
    /** Saves a new token hash with its original expiration. A conflicting hash must remain unchanged. */
    boolean create(UUID accountId, UUID sessionId, String tokenHash, Instant expiresAt);

    SessionStatus check(UUID accountId, UUID sessionId);

    void logout(String tokenHash);

    /** Finds the session a token hash was issued for, whether or not the token is still current. */
    Optional<StoredSession> find(String tokenHash);

    /**
     * Atomically replaces the session's current token hash. Submitting a used token for an active session ends it
     * as SESSION_COMPROMISED. Returns ACTIVE only when the new hash was stored.
     */
    SessionStatus rotate(String tokenHash, String newTokenHash);

    record StoredSession(UUID accountId, UUID sessionId, Instant expiresAt) {
    }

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
