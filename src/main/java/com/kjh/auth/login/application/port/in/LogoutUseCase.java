package com.kjh.auth.login.application.port.in;

public interface LogoutUseCase {
    void logout(String refreshToken);
}
