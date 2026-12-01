package com.kjh.auth.adapter.in.web.dto;

public record LoginResponse(String accessToken, String refreshToken) {
    @Override
    public String toString() {
        return "LoginResponse[]";
    }
}
