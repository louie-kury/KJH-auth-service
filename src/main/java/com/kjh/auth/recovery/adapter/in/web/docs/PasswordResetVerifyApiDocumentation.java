package com.kjh.auth.recovery.adapter.in.web.docs;

import com.kjh.auth.common.adapter.in.web.dto.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.parameters.RequestBody;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Operation(
    summary = "비밀번호 재설정 인증번호 검증",
    description = "아이디·가입 이메일·6자리 인증번호를 검증합니다. 성공 시 코드를 소비하고 5분 유효한 일회용 resetToken을 "
            + "발급합니다. 계정 불일치·번호 오류·만료·사용됨은 동일한 오류입니다. 코드별 5회 실패 시 폐기하고 "
            + "이메일별 최근 1시간 실패 10회, 전체 최근 1분 요청 600회로 제한합니다.",
    tags = "비밀번호 재설정",
    requestBody = @RequestBody(
        required = true,
        content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = PasswordResetVerifyApiDocumentation.VerifyRequest.class))
    ),
    responses = {
        @ApiResponse(
            responseCode = "200",
            description = "검증 완료. 계정과 재설정 용도에 묶인 토큰을 반환합니다.",
            headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
            content = @Content(mediaType = "application/json",
                schema = @Schema(implementation = PasswordResetVerifyApiDocumentation.Verified.class))
        ),
        @ApiResponse(
            responseCode = "400",
            description = "VALIDATION_FAILED 또는 INVALID_RESET_CODE",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
        ),
        @ApiResponse(
            responseCode = "429",
            description = "RATE_LIMITED: 검증 요청 한도 초과",
            headers = @Header(name = "Retry-After", schema = @Schema(type = "integer", example = "60")),
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
        ),
        @ApiResponse(
            responseCode = "503",
            description = "SERVICE_UNAVAILABLE: 계정 조회·인증 저장소 장애",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
        )
    }
)
public @interface PasswordResetVerifyApiDocumentation {
    record VerifyRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "guardian1") String loginId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "guardian@example.com") String email,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "123456", pattern = "[0-9]{6}") String code) {}

    record Verified(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = "200") int code,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) TokenData data) {}

    record TokenData(
            @Schema(description = "5분 유효한 일회용 재설정 토큰. 비밀번호 변경 API에만 사용합니다.",
                    requiredMode = Schema.RequiredMode.REQUIRED) String resetToken) {}
}
