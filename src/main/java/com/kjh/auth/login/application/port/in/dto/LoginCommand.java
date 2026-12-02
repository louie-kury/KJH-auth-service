package com.kjh.auth.login.application.port.in.dto;

import com.kjh.auth.account.domain.LoginId;

import java.util.Objects;

public record LoginCommand(LoginId loginId, String password) {
    public LoginCommand {
        Objects.requireNonNull(loginId);
        Objects.requireNonNull(password);
    }

    @Override
    public String toString() {
        return "LoginCommand[]";
    }
}
