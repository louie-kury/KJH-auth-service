package com.kjh.auth.common.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

@Schema(requiredProperties = {"accessToken", "refreshToken", "sessionId", "accessTokenExpiresAt", "sessionExpiresAt"})
public record RefreshResponse(
        @Schema(description = "새 Access JWT. 예시는 가상 값", example = "example-access-token") String accessToken,
        @Schema(description = "새 Refresh Token. 이전 토큰은 더 이상 사용할 수 없음. 예시는 가상 값",
                example = "example-refresh-token") String refreshToken,
        @Schema(description = "변경되지 않는 Auth 세션 ID") UUID sessionId,
        @Schema(description = "실제 발급된 Access Token의 UTC 만료 시각") Instant accessTokenExpiresAt,
        @Schema(description = "로그인 시 정해진 세션의 UTC 절대 만료 시각. 갱신으로 연장되지 않음") Instant sessionExpiresAt) {
    @Override
    public String toString() {
        return "RefreshResponse[]";
    }
}
