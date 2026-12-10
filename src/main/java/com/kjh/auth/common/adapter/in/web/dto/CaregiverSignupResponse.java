package com.kjh.auth.common.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(requiredProperties = {"uuid", "loginId", "nickname"})
public record CaregiverSignupResponse(
        @Schema(description = "공개 계정 UUID. 예시는 가상 값", example = "550e8400-e29b-41d4-a716-446655440000") String uuid,
        @Schema(description = "가입한 아이디", example = "caregiver01") String loginId,
        @Schema(description = "가입한 닉네임", example = "초코보호자") String nickname) {
}
