package com.kjh.auth.login.application.port.out;

import java.time.Instant;
import java.util.UUID;

public interface AccessTokenIssuer {
    IssuedAccessToken issue(UUID accountUuid, UUID sessionId);

    record IssuedAccessToken(String value, Instant expiresAt) {
        @Override
        public String toString() {
            return "IssuedAccessToken[expiresAt=" + expiresAt + "]";
        }
    }

    final class UnavailableException extends RuntimeException {
        public UnavailableException(Throwable cause) {
            super(cause);
        }
    }
}
