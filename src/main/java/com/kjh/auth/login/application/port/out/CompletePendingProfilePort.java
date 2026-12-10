package com.kjh.auth.login.application.port.out;

import java.util.UUID;

public interface CompletePendingProfilePort {
    boolean completeIfPresent(long accountId, UUID accountUuid);
}
