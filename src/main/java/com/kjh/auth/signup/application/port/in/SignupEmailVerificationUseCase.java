package com.kjh.auth.signup.application.port.in;

import com.kjh.auth.account.domain.Email;

public interface SignupEmailVerificationUseCase {
    void sendCode(Email email, String clientIp);
    void countVerificationRequest(String clientIp);
    String verifyCode(Email email, String code);
    void revokeProof(String proof);
}
