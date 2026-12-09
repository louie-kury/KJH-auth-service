package com.kjh.auth.recovery.application.port.out;

import com.kjh.auth.account.domain.Email;

public interface PasswordResetCodeStore {
    // False requests another candidate when the previous code has the same digest.
    boolean reserve(Email email, String issuanceId, String digest);

    boolean activate(Email email, String issuanceId, String digest);

    void cancel(Email email, String issuanceId);
}
