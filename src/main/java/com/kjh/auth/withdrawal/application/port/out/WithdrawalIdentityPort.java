package com.kjh.auth.withdrawal.application.port.out;

import java.time.Instant;
import java.util.UUID;

public interface WithdrawalIdentityPort {
    Identity authenticate(String accessToken);

    /** {@code issuedAt} is the access token's iat, which equals the login time until refresh exists. */
    record Identity(UUID accountId, UUID sessionId, Instant issuedAt) {}
}
