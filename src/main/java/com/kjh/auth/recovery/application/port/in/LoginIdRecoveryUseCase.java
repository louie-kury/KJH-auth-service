package com.kjh.auth.recovery.application.port.in;

import com.kjh.auth.account.domain.Email;

public interface LoginIdRecoveryUseCase {
    void countRequest();
    void recover(Email email);
}
