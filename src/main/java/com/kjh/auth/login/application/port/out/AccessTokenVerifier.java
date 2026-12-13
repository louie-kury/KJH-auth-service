package com.kjh.auth.login.application.port.out;

import java.time.Instant;
import java.util.UUID;

public interface AccessTokenVerifier {
    /** Throws {@link InvalidAccessTokenException} for any token that is not a valid Access JWT. */
    Identity verify(String accessToken);

    /** {@code issuedAt} is the access token's iat, which equals the login time until refresh exists. */
    record Identity(UUID accountId, UUID sessionId, Instant issuedAt, Instant expiresAt) {}

    final class InvalidAccessTokenException extends RuntimeException {
        public InvalidAccessTokenException() {
            super("Invalid access token");
        }
    }
}
