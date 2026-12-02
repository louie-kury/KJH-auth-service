package com.kjh.auth.login.application.port.out;

import java.time.Instant;
import java.util.UUID;

public interface RefreshTokenStore {
    /** Saves a new token hash with its original expiration. A conflicting hash must remain unchanged. */
    void save(UUID accountUuid, String tokenHash, Instant expiresAt);

    final class UnavailableException extends RuntimeException {
        public UnavailableException() {
        }

        public UnavailableException(Throwable cause) {
            super(cause);
        }
    }
}
