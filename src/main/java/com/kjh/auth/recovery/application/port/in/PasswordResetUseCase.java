package com.kjh.auth.recovery.application.port.in;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.LoginId;

public interface PasswordResetUseCase {
    void countSendRequest();

    void sendCode(LoginId loginId, Email email);

    void countVerificationRequest();

    String verifyCode(LoginId loginId, Email email, String code);

    void countResetRequest();

    void resetPassword(String token, String password, String passwordConfirm);
}
