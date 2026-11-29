package com.kjh.auth.application.port.in.dto;

import com.kjh.auth.domain.model.LoginId;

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
