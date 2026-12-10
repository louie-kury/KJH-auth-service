package com.kjh.auth.withdrawal.application.port.out;

import java.util.UUID;

public interface WithdrawalIdentityPort {
    Identity authenticate(String accessToken);

    record Identity(UUID accountId, UUID sessionId) {}
}
