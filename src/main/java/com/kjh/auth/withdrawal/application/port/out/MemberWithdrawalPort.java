package com.kjh.auth.withdrawal.application.port.out;

import java.util.UUID;

public interface MemberWithdrawalPort {
    // True only after Member confirms all cleanup has committed; retries must be idempotent.
    boolean withdrawProfile(UUID accountId);
}
