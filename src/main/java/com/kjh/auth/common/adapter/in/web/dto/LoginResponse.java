package com.kjh.auth.common.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

@Schema(requiredProperties = {"accessToken", "refreshToken", "sessionId", "accessTokenExpiresAt",
        "sessionExpiresAt", "replacedPreviousSession"})
public record LoginResponse(
        @Schema(description = "Access JWT. 예시는 가상 값", example = "example-access-token") String accessToken,
        @Schema(description = "7일간 유효한 Refresh Token. 예시는 가상 값", example = "example-refresh-token") String refreshToken,
        @Schema(description = "Access JWT의 sid와 같은 Auth 세션 ID") UUID sessionId,
        @Schema(description = "실제 발급된 Access Token의 UTC 만료 시각") Instant accessTokenExpiresAt,
        @Schema(description = "로그인부터 최대 7일인 세션의 UTC 절대 만료 시각") Instant sessionExpiresAt,
        @Schema(description = "기존 활성 세션을 교체했는지 여부") boolean replacedPreviousSession) {
    @Override
    public String toString() {
        return "LoginResponse[]";
    }
}
