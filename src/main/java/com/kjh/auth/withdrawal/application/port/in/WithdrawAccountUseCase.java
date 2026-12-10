package com.kjh.auth.withdrawal.application.port.in;

public interface WithdrawAccountUseCase {
    void withdraw(String accessToken, String password);
}
