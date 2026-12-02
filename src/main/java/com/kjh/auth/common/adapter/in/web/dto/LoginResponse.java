package com.kjh.auth.common.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(requiredProperties = {"accessToken", "refreshToken"})
public record LoginResponse(
        @Schema(description = "15분간 유효한 Access JWT. 예시는 가상 값", example = "example-access-token") String accessToken,
        @Schema(description = "7일간 유효한 Refresh Token. 예시는 가상 값", example = "example-refresh-token") String refreshToken) {
    @Override
    public String toString() {
        return "LoginResponse[]";
    }
}
