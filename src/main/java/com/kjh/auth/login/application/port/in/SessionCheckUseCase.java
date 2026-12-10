package com.kjh.auth.login.application.port.in;

import com.kjh.auth.login.domain.SessionStatus;
import java.util.UUID;

public interface SessionCheckUseCase {
    SessionStatus check(UUID accountId, UUID sessionId);
}
