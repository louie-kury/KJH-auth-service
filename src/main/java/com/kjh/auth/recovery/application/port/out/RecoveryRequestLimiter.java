package com.kjh.auth.recovery.application.port.out;

import com.kjh.auth.account.domain.Email;

public interface RecoveryRequestLimiter {
    void countGlobalRequest();
    void countEmailRequest(Email email);
}
