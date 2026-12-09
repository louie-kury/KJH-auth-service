package com.kjh.auth.withdrawal.adapter.in.web.docs;

import com.kjh.auth.common.adapter.in.web.dto.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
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
    summary = "비밀번호 재확인 후 회원탈퇴",
    description = "Bearer Access JWT의 sub·sid와 활성 Auth 세션으로 본인을 확인합니다. 계정 ID를 받지 않습니다. "
            + "현재 비밀번호는 NFC 정규화 후 확인합니다. 성공 시 복구할 수 없고 기존 세션을 모두 종료합니다. "
            + "200은 Auth 탈퇴 커밋을 뜻하며 Member 정리는 완료 확인까지 영속 재시도합니다. "
            + "응답 유실 후 재요청은 종료된 세션으로 401입니다. 소셜 전용 계정은 409입니다.",
    tags = "회원탈퇴",
    parameters = @Parameter(
        name = "Authorization",
        in = ParameterIn.HEADER,
        description = "로그인 시 발급된 Access JWT",
        example = "Bearer <access-token>",
        required = true,
        schema = @Schema(type = "string")
    ),
    requestBody = @RequestBody(
        required = true,
        content = @Content(
            mediaType = "application/json",
            schema = @Schema(implementation = WithdrawalApiDocumentation.WithdrawalRequest.class)
        )
    ),
    responses = {
        @ApiResponse(
            responseCode = "200",
            description = "Auth 탈퇴 완료. Member 정리는 완료 확인까지 재시도합니다.",
            headers = @Header(name = "Cache-Control", schema = @Schema(example = "no-store")),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = WithdrawalApiDocumentation.WithdrawalSuccess.class)
            )
        ),
        @ApiResponse(
            responseCode = "400",
            description = "VALIDATION_FAILED: password 문자열만 허용합니다.",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class))
        ),
        @ApiResponse(
            responseCode = "401",
            description = "AUTHENTICATION_REQUIRED 또는 INVALID_PASSWORD",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class))
        ),
        @ApiResponse(
            responseCode = "409",
            description = "WITHDRAWAL_NOT_ALLOWED: 로컬 비밀번호가 없는 계정",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class))
        ),
        @ApiResponse(responseCode = "413", description = "REQUEST_BODY_TOO_LARGE"),
        @ApiResponse(responseCode = "415", description = "UNSUPPORTED_MEDIA_TYPE"),
        @ApiResponse(
            responseCode = "503",
            description = "SERVICE_UNAVAILABLE: MySQL·Redis 장애. 이미 종료된 세션은 복구하지 않습니다.",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class))
        )
    }
)
public @interface WithdrawalApiDocumentation {
    record WithdrawalRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, accessMode = Schema.AccessMode.WRITE_ONLY)
            String password) {
        @Override
        public String toString() {
            return "WithdrawalRequest[redacted]";
        }
    }

    @Schema(requiredProperties = {"code", "data"})
    record WithdrawalSuccess(
            @Schema(example = "200", _const = "200") int code,
            @Schema(types = "null") Object data) {}
}
