package com.kjh.auth.login.application.port.in;

import com.kjh.auth.login.application.port.in.dto.RefreshResult;
import java.util.UUID;

public interface RefreshUseCase {
    /** Retrying the same token with the same key within 60 seconds returns the first result. */
    RefreshResult refresh(String refreshToken, UUID idempotencyKey);
}
