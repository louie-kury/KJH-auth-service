package com.kjh.auth.recovery.application.port.out;

import com.kjh.auth.account.domain.Email;

public interface PasswordResetEmailSender {
    void send(Email email, String code);
}
