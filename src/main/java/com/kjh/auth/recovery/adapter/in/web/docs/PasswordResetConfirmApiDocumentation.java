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
    summary = "본인 확인한 계정의 비밀번호 재설정",
    description = "일회용 resetToken으로 대상을 결정하며 계정 ID는 받지 않습니다. 새 비밀번호와 확인 값은 NFC 정규화 후 "
            + "같아야 하며 가입과 같은 비밀번호 정책을 적용합니다. 토큰 소비 후 비밀번호 변경과 모든 기존 Auth 세션 종료를 "
            + "처리합니다. 비밀번호 입력 오류는 토큰을 보존하지만 소비 이후 장애는 다시 이메일 인증해야 합니다. "
            + "전체 최근 1분 600회로 제한합니다. 세션 저장소가 없는 JWT 비활성 모드는 503입니다.",
    tags = "비밀번호 재설정",
    requestBody = @RequestBody(
        required = true,
        content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = PasswordResetConfirmApiDocumentation.ConfirmRequest.class))
    ),
    responses = {
        @ApiResponse(
            responseCode = "200",
            description = "변경 완료. 자동 로그인하지 않으며 기존 Auth 세션은 종료됩니다.",
            headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
            content = @Content(mediaType = "application/json",
                schema = @Schema(implementation = PasswordResetConfirmApiDocumentation.Confirmed.class))
        ),
        @ApiResponse(
            responseCode = "400",
            description = "VALIDATION_FAILED, INVALID_PASSWORD 또는 INVALID_RESET_TOKEN",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
        ),
        @ApiResponse(
            responseCode = "429",
            description = "RATE_LIMITED: 변경 요청 한도 초과",
            headers = @Header(name = "Retry-After", schema = @Schema(type = "integer", example = "60")),
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
        ),
        @ApiResponse(
            responseCode = "503",
            description = "SERVICE_UNAVAILABLE: 변경·세션 저장소 장애. 토큰 소비 후라면 이메일을 다시 인증해야 합니다.",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
        )
    }
)
public @interface PasswordResetConfirmApiDocumentation {
    record ConfirmRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String resetToken,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, accessMode = Schema.AccessMode.WRITE_ONLY)
            String password,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, accessMode = Schema.AccessMode.WRITE_ONLY)
            String passwordConfirm) {}

    record Confirmed(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = "200") int code,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) ConfirmedData data) {}

    record ConfirmedData(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                    example = "비밀번호가 재설정되었습니다. 다시 로그인해 주세요.") String message) {}
}
