package com.kjh.auth.recovery.adapter.in.web;

import com.kjh.auth.common.adapter.in.web.dto.ErrorResponse;
import com.kjh.auth.common.adapter.in.web.dto.SuccessResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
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
    summary = "가입 이메일로 로그인 아이디 발송",
    description = "가입 여부·복구 대상 여부·발송 실패와 무관하게 동일한 202를 반환합니다. "
            + "아이디 찾기 전체 최근 1분 100회, 이메일별 60초 간격·최근 1시간 5회 제한입니다. "
            + "이메일별 제한은 미등록 이메일에도 적용하며 IP는 사용하지 않습니다. 동기 발송이므로 응답 시간 차이는 남습니다.",
    tags = "아이디 찾기",
    requestBody = @RequestBody(
        required = true,
        content = @Content(mediaType = "application/json", schema = @Schema(implementation = EmailRequest.class))
    ),
    responses = {
        @ApiResponse(responseCode = "202", description = "요청 접수. 메일 전달 성공을 보장하지 않습니다.",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = SuccessResponse.class),
                examples = @ExampleObject(value = "{\"code\":202,\"data\":{\"message\":\"입력한 이메일로 가입된 계정이 있으면 아이디를 보내드립니다.\"}}"))),
        @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: 이메일·JSON 형식 오류",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "429", description = "RATE_LIMITED: 전체 또는 이메일별 한도 초과",
            headers = @Header(name = "Retry-After", description = "다시 요청할 때까지 남은 초",
                schema = @Schema(type = "integer", format = "int64")),
            content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "503", description = "SERVICE_UNAVAILABLE: DB·Redis 처리 장애",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "413", ref = "#/components/responses/RequestBodyTooLarge"),
        @ApiResponse(responseCode = "415", ref = "#/components/responses/UnsupportedMediaType"),
        @ApiResponse(responseCode = "500", ref = "#/components/responses/InternalServerError")
    }
)
public @interface LoginIdRecoveryApiDocumentation {}

record EmailRequest(@Schema(description = "가입 이메일", example = "guardian@example.com",
        requiredMode = Schema.RequiredMode.REQUIRED) String email) {}
