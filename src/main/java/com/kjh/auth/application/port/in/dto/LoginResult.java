package com.kjh.auth.application.port.in.dto;

public record LoginResult(String accessToken, String refreshToken) {
    @Override
    public String toString() {
        return "LoginResult[]";
    }
}
