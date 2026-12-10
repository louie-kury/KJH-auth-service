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
    summary = "비밀번호 재설정 인증번호 발송",
    description = "아이디와 가입 이메일이 일치하는 활성·미탈퇴 로컬 계정에 5분 유효한 인증번호를 보냅니다. "
            + "불일치·발송 실패도 동일한 202이며 동기 발송에 따른 시간 차이는 남습니다. "
            + "전체 최근 1분 100회, 이메일별 60초 간격·최근 1시간 5회 제한은 일치 여부와 무관하게 적용합니다.",
    tags = "비밀번호 재설정",
    requestBody = @RequestBody(
        required = true,
        content = @Content(mediaType = "application/json", schema = @Schema(implementation = PasswordResetCodeApiDocumentation.CodeRequest.class))
    ),
    responses = {
        @ApiResponse(
            responseCode = "202",
            description = "요청 접수. 실제 메일 전달을 보장하지 않습니다.",
            headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = PasswordResetCodeApiDocumentation.Accepted.class))
        ),
        @ApiResponse(
            responseCode = "400",
            description = "VALIDATION_FAILED: 아이디·이메일·JSON 형식 오류",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
        ),
        @ApiResponse(
            responseCode = "429",
            description = "RATE_LIMITED: 전체 또는 이메일별 요청 한도 초과",
            headers = @Header(name = "Retry-After", schema = @Schema(type = "integer", example = "60")),
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
        ),
        @ApiResponse(
            responseCode = "503",
            description = "SERVICE_UNAVAILABLE: 계정 조회·요청 제한 저장소 장애",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
        )
    }
)
public @interface PasswordResetCodeApiDocumentation {
    record CodeRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "guardian1") String loginId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "guardian@example.com") String email) {}

    record Accepted(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = "202") int code,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) AcceptedData data) {}

    record AcceptedData(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED,
                    example = "아이디와 이메일이 일치하는 계정이 있으면 인증번호를 보내드립니다.") String message) {}
}
