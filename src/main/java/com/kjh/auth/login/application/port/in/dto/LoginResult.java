package com.kjh.auth.login.application.port.in.dto;

public record LoginResult(String accessToken, String refreshToken) {
    @Override
    public String toString() {
        return "LoginResult[]";
    }
}
