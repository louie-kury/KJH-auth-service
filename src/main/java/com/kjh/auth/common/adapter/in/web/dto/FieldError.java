package com.kjh.auth.common.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(requiredProperties = {"field", "message"})
public record FieldError(
        @Schema(description = "오류가 발생한 요청 필드 이름", example = "loginId") String field,
        @Schema(description = "사용자에게 보여 줄 필드별 안내", example = "아이디를 입력해 주세요.") String message) {}
